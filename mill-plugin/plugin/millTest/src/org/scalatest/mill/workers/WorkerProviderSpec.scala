package org.scalatest.mill.workers

import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutionException
import mill.api.Result
import mill.javalib.testrunner.TestArgs
import mill.javalib.testrunner.TestResult
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerResultEntry
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.ForkedJob
import org.scalatest.mill.RecordingFork
import org.scalatest.mill.SampleJvmTestModuleInputs
import org.scalatest.mill.SampleSuite
import org.scalatest.mill.SampleTaskCtx
import org.scalatest.mill.SampleTest
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.Workers.workerOf
import org.scalatest.mill.arguments.SuiteMatchers
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.wordspec.AnyWordSpec
import scala.concurrent.Await
import scala.concurrent.Future
import scala.concurrent.Promise
import scala.concurrent.duration.DurationInt
import scala.util.Failure
import scala.util.Success
import scala.util.Try

final class WorkerProviderSpec extends AnyWordSpec with should.Matchers {

  private def planOf(forkGroups: Seq[Seq[String]]): WorkPlan =
    new WorkPlanner.Impl(forkGroups.map(_.map(TestClassName(_))), SuiteMatchers(Nil), testDiscovery = None, filesystemIgnoresCase = false)
      .plan(SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test")))
      .fold(failure => fail(failure.message), identity)

  private final class WorkersUnderTest(
      moduleDirectory: os.Path,
      inputs: JvmTestModuleInputs,
      jobs: Int = 1,
      forkedJob: ForkedJob = ForkedJob.Fails,
      haltOnFailure: Boolean = false,
      toEntry: TestResult => WorkerResultEntry = WorkerProvider.entryOf
  ) {

    private val plan: WorkPlan = planOf(inputs.forkGroups)

    private val fork: RecordingFork = new RecordingFork(forkedJob)

    private val arguments: Seq[String] = Seq("-z", "refund")

    private val ctx: SampleTaskCtx = new SampleTaskCtx(moduleDirectory, fork, jobs)

    def ofQueue: Seq[WorkerLauncher] = plan.forkGroups.flatMap(new WorkerProvider.Queue(plan, inputs, arguments, haltOnFailure, moduleDirectory, ctx, toEntry).workersFor)

    def ofBatches: Seq[WorkerLauncher] = plan.forkGroups.flatMap(new WorkerProvider.Batch(plan, inputs, arguments, haltOnFailure, moduleDirectory, ctx, toEntry).workersFor)

    def forkedDirectories: Seq[os.Path] = fork.forkedDirectories

    def argumentsWithEventLogOf(launcher: WorkerLauncher): Seq[String] = arguments ++ RunnerArgument.forEventLogFile(eventLogFileOf(launcher).toNIO)

    /** Launch the worker. Where it does not fork, its JVM does not write a result if its classpath is empty. */
    def launch(launcher: WorkerLauncher, requestStart: () => Boolean = () => true): Future[WorkerExit] =
      launcher.launch(eventLogFileOf(launcher), new RunnerOutputCapture(StandardCharsets.UTF_8), requestStart)

    def exitIfNotAllowedToStart(launcher: WorkerLauncher): WorkerExit = Await.result(launch(launcher, () => false), 5.seconds)

    private def eventLogFileOf(launcher: WorkerLauncher): os.Path = launcher.directory / "event-log.jsonl"

    /** Launch the worker, stopping it before its process starts where it does not fork. */
    def launchStoppingBeforeItsProcess(launcher: WorkerLauncher): LaunchedOn = {
      val stopped = new IllegalStateException("stopped before the process started")
      val launched = Try(launch(launcher, () => throw stopped))
      if (launched == Failure(stopped) && fork.forkedDirectories.isEmpty)
        LaunchedOn.ThisThread
      else
        LaunchedOn.Fork(fork.forkedDirectories)
    }
  }

  private enum LaunchedOn {
    case ThisThread
    case Fork(directories: Seq[os.Path])
  }

  private def withWorkers[A](
      forkGroups: Seq[Seq[String]],
      testParallelism: Boolean = false,
      jobs: Int = 4,
      forkedJob: ForkedJob = ForkedJob.Fails,
      haltOnFailure: Boolean = false,
      toEntry: TestResult => WorkerResultEntry = WorkerProvider.entryOf
  )(test: (WorkersUnderTest, os.Path) => A): A =
    TemporaryFolder.within("worker-provider") { moduleDirectory =>
      val inputs = SampleJvmTestModuleInputs.of(forkGroups, testParallelism)
      test(new WorkersUnderTest(moduleDirectory, inputs, jobs, forkedJob, haltOnFailure, toEntry), moduleDirectory)
    }

  private val twoForkGroups: Seq[Seq[String]] = Seq(Seq("samples.B1", "samples.B2"), Seq("samples.A1", "samples.A2"))

  private val result: Result[(String, Seq[TestResult])] = Result.Success(("", Seq(TestResult("samples.A1", "refunds a payment", duration = 0, "Success"))))

  /**
   * Launches a worker in a forked job that is still running when the launch returns, then ends the job with `jobResult`.
   * Converting an entry of the worker's result throws `error`. Returns what the worker failed with.
   */
  private def failureOfConversion(error: LinkageError, forkGroups: Seq[Seq[String]], jobResult: Any)(launchersOf: WorkersUnderTest => Seq[WorkerLauncher]): Throwable = {
    val job = Promise[Any]()
    withWorkers(forkGroups, testParallelism = true, forkedJob = ForkedJob.EndsWith(job.future), toEntry = _ => throw error) { (workers, _) =>
      val exit = workers.launch(launchersOf(workers).head)
      job.success(jobResult)
      // A `Future` boxes an `Error` in an `ExecutionException`.
      (the[ExecutionException] thrownBy Await.result(exit, 5.seconds)).getCause
    }
  }

  private def testArgsOf(launcher: WorkerLauncher): TestArgs = upickle.read[TestArgs](os.read(launcher.directory / "testargs"))

  private def workersAndDirectories(launchers: Seq[WorkerLauncher]): Seq[(Worker, os.Path)] =
    launchers.map(launcher => (launcher.worker, launcher.directory))

  "The workers of a module's queue" when {
    "test parallelism is off" when {
      "the module has one fork group" should {
        "be one worker in the module's directory, with the group's classes queued there" in {
          withWorkers(Seq(Seq("samples.A1", "samples.B1"))) { (workers, moduleDirectory) =>
            workersAndDirectories(workers.ofQueue) shouldBe Seq((workerOf(0), moduleDirectory))
            os.list(moduleDirectory / "test-classes").map(_.last) shouldBe Seq("samples.A1", "samples.B1")
          }
        }
      }

      "the module has two fork groups" should {
        "be one worker for each group, in the group's directory" in {
          withWorkers(twoForkGroups) { (workers, moduleDirectory) =>
            workersAndDirectories(workers.ofQueue) shouldBe Seq(
              (workerOf(0), moduleDirectory / "group-0-samples.B1"),
              (workerOf(1), moduleDirectory / "group-1-samples.A1")
            )
          }
        }
      }
    }

    "test parallelism is on" when {
      "a fork group holds fewer classes than the jobs" should {
        "be one worker for each class, indexed from 0 in its fork group, each in its own directory in the group's" in {
          withWorkers(Seq(Seq("samples.B1", "samples.B2", "samples.B3"), Seq("samples.A1", "samples.A2")), testParallelism = true) { (workers, moduleDirectory) =>
            workersAndDirectories(workers.ofQueue) shouldBe Seq(
              (workerOf(0, 0), moduleDirectory / "group-0-samples.B1" / "worker-0"),
              (workerOf(0, 1), moduleDirectory / "group-0-samples.B1" / "worker-1"),
              (workerOf(0, 2), moduleDirectory / "group-0-samples.B1" / "worker-2"),
              (workerOf(1, 0), moduleDirectory / "group-1-samples.A1" / "worker-0"),
              (workerOf(1, 1), moduleDirectory / "group-1-samples.A1" / "worker-1")
            )
          }
        }
      }

      "a fork group holds more classes than the jobs" should {
        "be as many workers as the jobs" in {
          withWorkers(Seq(Seq("samples.A1", "samples.A2", "samples.B1")), testParallelism = true, jobs = 2) { (workers, _) =>
            workers.ofQueue.map(_.worker) shouldBe Seq(workerOf(0, 0), workerOf(0, 1))
          }
        }
      }

      "a fork group has ten workers" should {
        "pad each worker's index to two digits in the name of the directory it forks in" in {
          withWorkers(Seq((0 until 10).map(index => s"samples.S$index")), testParallelism = true, jobs = 10) { (workers, moduleDirectory) =>
            val launchers = workers.ofQueue
            launchers.take(2).map(_.directory) shouldBe Seq(moduleDirectory / "worker-00", moduleDirectory / "worker-01")
            launchers.last.worker shouldBe workerOf(0, 9)
            launchers.foreach(workers.launch(_))
            workers.forkedDirectories shouldBe launchers.map(_.directory)
          }
        }
      }

      "the module queues exactly one class" should {
        "be one worker in the module's directory, as Mill runs it without parallelism" in {
          withWorkers(Seq(Nil, Seq("samples.A1")), testParallelism = true) { (workers, moduleDirectory) =>
            workersAndDirectories(workers.ofQueue) shouldBe Seq((workerOf(1), moduleDirectory))
          }
        }
      }

      "the jobs are 1" should {
        "be one worker for each fork group, still in a directory of its own" in {
          withWorkers(Seq(Seq("samples.A1", "samples.A2")), testParallelism = true, jobs = 1) { (workers, moduleDirectory) =>
            workersAndDirectories(workers.ofQueue) shouldBe Seq((workerOf(0), moduleDirectory / "worker-0"))
          }
        }
      }
    }
  }

  "Launching a worker of a module's queue" when {
    "the worker's directory is its fork group's" should {
      "run the worker on this thread" in {
        withWorkers(Seq(Seq("samples.A1", "samples.A2"))) { (workers, _) =>
          workers.launchStoppingBeforeItsProcess(workers.ofQueue.head) shouldBe LaunchedOn.ThisThread
        }
      }
    }

    "the worker has a directory of its own" should {
      "fork the worker in that directory" in {
        withWorkers(Seq(Seq("samples.A1", "samples.A2")), testParallelism = true) { (workers, moduleDirectory) =>
          workers.launchStoppingBeforeItsProcess(workers.ofQueue.last) shouldBe LaunchedOn.Fork(Seq(moduleDirectory / "worker-1"))
        }
      }
    }

    "the forked job of the worker fails" should {
      "return that failure" in {
        withWorkers(Seq(Seq("samples.A1", "samples.A2")), testParallelism = true) { (workers, _) =>
          val launcher = workers.ofQueue.head
          val thrown = the[IllegalStateException] thrownBy Await.result(workers.launch(launcher), 5.seconds)
          thrown should have message s"the body forked in ${launcher.directory} does not run"
        }
      }
    }

    "the worker's process starts" should {
      "give it the module's arguments, then the one that names its event log" in {
        withWorkers(Seq(Seq("samples.A1"))) { (workers, _) =>
          val launcher = workers.ofQueue.head
          workers.launch(launcher)
          testArgsOf(launcher).arguments shouldBe workers.argumentsWithEventLogOf(launcher)
        }
      }
    }

    "the worker's process starts, and `scalatest/test` halts on failure" should {
      "pass it the argument that makes it halt, after the argument that names its event log" in {
        withWorkers(Seq(Seq("samples.A1")), haltOnFailure = true) { (workers, _) =>
          val launcher = workers.ofQueue.head
          workers.launch(launcher)
          testArgsOf(launcher).arguments shouldBe workers.argumentsWithEventLogOf(launcher) ++ RunnerArgument.forHaltOnFailure
        }
      }
    }

    "the worker runs in a forked job, and converting its result throws a `LinkageError`" should {
      "fail the worker with that error" in {
        val error = new NoSuchMethodError("TestResult.selector")
        // Mill's queue gives the number of classes that the worker took and the name of its fork group, then the result.
        failureOfConversion(error, Seq(Seq("samples.A1", "samples.A2")), jobResult = (1, "core", Some(result)))(_.ofQueue) shouldBe error
      }
    }

    "the worker's process writes its result" should {
      "give an exit that has the test class and the name of each test in the result" in {
        TemporaryFolder.within("worker-provider") { workspace =>
          val refunds = SampleSuite("RefundSuite", Seq(SampleTest("refunds a payment"), SampleTest("refuses a second refund", failureMessage = Some("refunded twice"))))
          val workers = new WorkersUnderTest(workspace / "module", SampleJvmTestModuleInputs.running(Seq(refunds), workspace))
          Await.result(workers.launch(workers.ofQueue.head), 30.seconds) shouldBe WorkerExit.WithResult(
            refunds.tests.map(test => WorkerResultEntry(TestClassName(refunds.className), test.name)).toVector
          )
        }
      }
    }
  }

  "A worker of a module's queue that is not allowed to start" when {
    Seq("it would run on this thread" -> false, "it would run in a forked job" -> true).foreach { case (whereItWouldRun, testParallelism) =>
      whereItWouldRun should {
        "not start, and leave every class in the queue" in {
          withWorkers(Seq(Seq("samples.A1", "samples.A2")), testParallelism, forkedJob = ForkedJob.RunsItsBody) { (workers, moduleDirectory) =>
            val launcher = workers.ofQueue.head
            workers.exitIfNotAllowedToStart(launcher) shouldBe WorkerExit.NotStarted
            launcher.assignedTestClasses shouldBe empty
            os.list(moduleDirectory / "test-classes").map(_.last) shouldBe Seq("samples.A1", "samples.A2")
          }
        }
      }
    }
  }

  "The test classes assigned to a worker of a module's queue" should {
    "be the classes that are no longer in the queue" in {
      withWorkers(Seq(Seq("samples.A1", "samples.A2"))) { (workers, moduleDirectory) =>
        val launcher = workers.ofQueue.head
        workers.launch(launcher)
        val stillQueued = os.list(moduleDirectory / "test-classes").map(_.last)
        stillQueued should have size 1
        launcher.assignedTestClasses.map(_.value) shouldBe Set("samples.A1", "samples.A2") -- stillQueued
      }
    }
  }

  "The workers of a module's batches" when {
    "the module has two fork groups, under test parallelism" should {
      "be one worker for each group, index 0, in the group's directory" in {
        withWorkers(twoForkGroups, testParallelism = true) { (workers, moduleDirectory) =>
          workersAndDirectories(workers.ofBatches) shouldBe Seq(
            (workerOf(0), moduleDirectory / "group-0-samples.B1"),
            (workerOf(1), moduleDirectory / "group-1-samples.A1")
          )
        }
      }
    }
  }

  "A module's batch worker that is not allowed to start" when {
    Seq("it would run on this thread" -> Seq(Seq("samples.A1", "samples.A2")), "it would run in a forked job" -> twoForkGroups).foreach { case (whereItWouldRun, forkGroups) =>
      whereItWouldRun should {
        "not start, and not be assigned a class" in {
          withWorkers(forkGroups, forkedJob = ForkedJob.RunsItsBody) { (workers, _) =>
            val launcher = workers.ofBatches.head
            workers.exitIfNotAllowedToStart(launcher) shouldBe WorkerExit.NotStarted
            launcher.assignedTestClasses shouldBe empty
          }
        }
      }
    }
  }

  "The test classes assigned to a module's batch worker" should {
    "be every class of its fork group, after the worker has started" in {
      withWorkers(Seq(Seq("samples.A1", "samples.A2"))) { (workers, _) =>
        val launcher = workers.ofBatches.head
        workers.launch(launcher)
        launcher.assignedTestClasses.map(_.value) shouldBe Set("samples.A1", "samples.A2")
      }
    }

    "be every class of its fork group, after the launch of the worker has failed" in {
      withWorkers(twoForkGroups) { (workers, _) =>
        val launcher = workers.ofBatches.head
        Await.ready(workers.launch(launcher), 5.seconds)
        launcher.assignedTestClasses.map(_.value) shouldBe Set("samples.B1", "samples.B2")
      }
    }
  }

  "Launching a module's batch worker" when {
    "the module has one fork group" should {
      "run the worker on this thread" in {
        withWorkers(Seq(Seq("samples.A1", "samples.A2")), testParallelism = true) { (workers, _) =>
          workers.launchStoppingBeforeItsProcess(workers.ofBatches.head) shouldBe LaunchedOn.ThisThread
        }
      }
    }

    "the module has two fork groups" should {
      "fork the worker in its fork group's directory" in {
        withWorkers(twoForkGroups) { (workers, moduleDirectory) =>
          workers.launchStoppingBeforeItsProcess(workers.ofBatches.head) shouldBe LaunchedOn.Fork(Seq(moduleDirectory / "group-0-samples.B1"))
        }
      }
    }

    "the worker's process starts" should {
      "select its fork group's classes" in {
        withWorkers(Seq(Seq("samples.A1", "samples.A2"))) { (workers, _) =>
          val launcher = workers.ofBatches.head
          workers.launch(launcher)
          testArgsOf(launcher).globSelectors shouldBe Left(Seq("samples.A1", "samples.A2"))
        }
      }

      "give it the module's arguments, then the one that names its event log" in {
        withWorkers(Seq(Seq("samples.A1"))) { (workers, _) =>
          val launcher = workers.ofBatches.head
          workers.launch(launcher)
          testArgsOf(launcher).arguments shouldBe workers.argumentsWithEventLogOf(launcher)
        }
      }
    }

    "the worker's process starts, and `scalatest/test` halts on failure" should {
      "pass it the argument that makes it halt, after the argument that names its event log" in {
        withWorkers(Seq(Seq("samples.A1")), haltOnFailure = true) { (workers, _) =>
          val launcher = workers.ofBatches.head
          workers.launch(launcher)
          testArgsOf(launcher).arguments shouldBe workers.argumentsWithEventLogOf(launcher) ++ RunnerArgument.forHaltOnFailure
        }
      }
    }

    "the worker runs in a forked job, and converting its result throws a `LinkageError`" should {
      "fail the worker with that error" in {
        val error = new NoSuchMethodError("TestResult.selector")
        failureOfConversion(error, twoForkGroups, jobResult = result)(_.ofBatches) shouldBe error
      }
    }

    "the worker's process exits without writing its result" should {
      "give an exit without a result" in {
        withWorkers(Seq(Seq("samples.A1"))) { (workers, _) =>
          workers.launch(workers.ofBatches.head).value shouldBe Some(Success(WorkerExit.WithoutResult))
        }
      }
    }
  }
}
