package org.scalatest.mill.workers

import java.util.concurrent.CountDownLatch
import org.scalatest.arguments.Arguments
import org.scalatest.arguments.ConfigMapEntryArgument
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ModuleResultState
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.DiscoveringJvmWorker
import org.scalatest.mill.EventLogs
import org.scalatest.mill.InMemoryJvmTestModule
import org.scalatest.mill.InMemoryJvmTestModule.Launch
import org.scalatest.mill.InMemoryJvmTestModule.forkGroupAt
import org.scalatest.mill.InMemoryJvmTestModule.planOf
import org.scalatest.mill.InMemoryJvmTestModule.withWorkerPerForkGroup
import org.scalatest.mill.RecordingFork
import org.scalatest.mill.SampleHaltOnFirstFailure
import org.scalatest.mill.SampleJvmTestModuleInputs
import org.scalatest.mill.SampleTaskCtx
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.SuiteEventLog
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.arguments.RunArguments
import org.scalatest.mill.workers.WorkPlanFailure.ForkGroupsShareFolders
import org.scalatest.wordspec.AnyWordSpec
import scala.concurrent.Future
import scala.concurrent.Promise

final class JvmTestModuleRunnerSpec extends AnyWordSpec with should.Matchers {

  private val completedRunWithNoSuite: Launch = Launch.writing(EventLogs.completedRun, WorkerExit.WithResult(Vector.empty))

  private val runWithAbortedSuite: String = {
    val suite = new SuiteEventLog("samples.Alpha1", tests = Nil)
    Seq(EventLogs.runStarted, suite.structure, suite.suiteStarting(1), suite.suiteAborted("beforeAll failed")(2), EventLogs.runEndedCompleted)
      .map(_ + "\n")
      .mkString
  }

  private def failuresOnceRun(module: InMemoryJvmTestModule): Seq[String] = {
    module.run()
    module.failures
  }

  private def moduleWhoseFirstForkGroupsFilesCannotBeWritten(haltOnFirstFailure: HaltOnFirstFailure = SampleHaltOnFirstFailure.disabled): InMemoryJvmTestModule =
    new InMemoryJvmTestModule(
      planOf(2),
      work => if (work == forkGroupAt(0)) throw new IllegalStateException("disk full") else Seq(completedRunWithNoSuite),
      haltOnFirstFailure = haltOnFirstFailure
    )

  "A runner for a module's settings" when {
    val forkGroupPerClass = Seq(Seq("samples.A1"), Seq("samples.B1"))
    val testArguments = Arguments.Parsed(configMapEntryArgument = Some(ConfigMapEntryArgument(Map("stage" -> "ci"))))

    final case class ModuleRun(forkedWorkerFolders: Seq[os.SubPath], state: ModuleResultState)

    /** The launch of every worker fails, because `RecordingFork` fails each job without running it. */
    def run(
      testBatchFrameworkTasks: Boolean,
      jvmWorker: DiscoveringJvmWorker = new DiscoveringJvmWorker,
      haltOnFailure: Boolean = false
    ): ModuleRun =
      TemporaryFolder.within("jvm-test-module-runner") { moduleDirectory =>
        val module = ModuleName("core.test")
        val consolidation = SelectedModulesConsolidation.start(Seq(module))
        val fork = new RecordingFork
        JvmTestModuleRunner
          .from(
            moduleName = module,
            consolidation = consolidation,
            inputs = SampleJvmTestModuleInputs.of(forkGroupPerClass, testParallelism = true, testBatchFrameworkTasks, jvmWorker),
            runArguments = RunArguments.from(testArguments, Arguments.Parsed()),
            moduleDirectory = moduleDirectory,
            filesystemIgnoresCase = false,
            haltOnFailure = haltOnFailure,
            haltOnFirstFailure = if (haltOnFailure) SampleHaltOnFirstFailure.enabled() else SampleHaltOnFirstFailure.disabled,
            taskCtx = new SampleTaskCtx(moduleDirectory, fork)
          )
          .run()
        ModuleRun(fork.forkedDirectories.map(_.subRelativeTo(moduleDirectory)), consolidation.state.modules.head)
      }

    "the module sets testBatchFrameworkTasks" should {
      "launch every worker as a batch, without test discovery" in {
        run(testBatchFrameworkTasks = true).forkedWorkerFolders shouldBe Seq(os.sub / "samples.A1", os.sub / "samples.B1")
      }
    }

    "the module sets testBatchFrameworkTasks, `scalatest/test` halts on failure, and the launch of each worker fails" should {
      "give each worker's test class the reason could not start" in {
        val testClassesNotRun = run(testBatchFrameworkTasks = true, haltOnFailure = true).state.testClassesNotRun
        testClassesNotRun.map(testClass => (testClass.className.value, testClass.reason)) shouldBe
          Seq(("samples.A1", NotRunReason.CouldNotStart), ("samples.B1", NotRunReason.CouldNotStart))
      }
    }

    "the module does not set testBatchFrameworkTasks" should {
      "launch every worker from Mill's test queue" in {
        run(testBatchFrameworkTasks = false, new DiscoveringJvmWorker(getTestTasks = _ => forkGroupPerClass.flatten)).forkedWorkerFolders shouldBe
          Seq(os.sub / "samples.A1" / "worker-0", os.sub / "samples.B1" / "worker-0")
      }
    }

    "`scalatest/test` halts on failure" should {
      "pass only the module's ScalaTest arguments to test discovery" in {
        var discoveryArguments = Vector.empty[Seq[String]]
        val jvmWorker = new DiscoveringJvmWorker(getTestTasks = { discovery =>
          discoveryArguments :+= discovery.args
          Nil
        })
        run(testBatchFrameworkTasks = false, jvmWorker, haltOnFailure = true)
        discoveryArguments shouldBe Seq(testArguments.args)
      }
    }
  }

  "Running a module's workers" when {
    "two workers share a fork group" should {
      "give each worker an event log file of its own, in the worker's folder" in {
        val module = new InMemoryJvmTestModule(planOf(1), _ => Seq.fill(2)(Launch.exiting(WorkerExit.NotStarted)))
        module.run()
        module.eventLogFiles shouldBe Seq(
          module.folder / "group-0" / "worker-0" / JvmTestModuleRunner.eventLogFileName,
          module.folder / "group-0" / "worker-1" / JvmTestModuleRunner.eventLogFileName
        )
      }
    }

    "a later worker dies while an earlier one is still running" should {
      "halt before the earlier worker ends" in {
        val earlierExit = Promise[WorkerExit]()
        val laterExit = Promise[WorkerExit]()
        val earlierWorker: Launch = { file =>
          file.append(EventLogs.completedRun)
          earlierExit.future
        }
        val module = new InMemoryJvmTestModule(
          planOf(2),
          work => Seq(if (work == forkGroupAt(0)) earlierWorker else _ => laterExit.future),
          beforeWait = () => laterExit.trySuccess(WorkerExit.WithoutResult),
          // The earlier worker does not exit until `scalatest/test` halts, so `run` returns only if it halts first.
          haltOnFirstFailure = SampleHaltOnFirstFailure.enabled(onHalt = () => earlierExit.trySuccess(WorkerExit.WithResult(Vector.empty)))
        )
        failuresOnceRun(module) shouldBe Seq("Worker 0 of fork group 1 ended before its run started")
      }
    }

    "a worker exits on a thread that has been interrupted" should {
      "record its end" in {
        val exit = Promise[WorkerExit]()
        def exitInterrupted(): Unit = {
          Thread.currentThread.interrupt()
          exit.success(WorkerExit.WithoutResult)
        }
        val module = new InMemoryJvmTestModule(
          planOf(1),
          _ => Seq(_ => exit.future),
          beforeWait = () => new Thread(() => exitInterrupted()).start()
        )
        failuresOnceRun(module) shouldBe Seq("Worker 0 of fork group 0 ended before its run started")
      }
    }

    "a worker runs to its end on the calling thread" should {
      "record its end before launching the next worker" in {
        var failuresAtNextLaunch = Seq.empty[String]
        lazy val module: InMemoryJvmTestModule = withWorkerPerForkGroup(
          Launch.exiting(WorkerExit.WithoutResult),
          file => {
            failuresAtNextLaunch = module.failures
            completedRunWithNoSuite(file)
          }
        )
        module.run()
        failuresAtNextLaunch shouldBe Seq("Worker 0 of fork group 0 ended before its run started")
      }
    }

    "starting a worker throws a NoSuchMethodError" should {
      "attach only the error to the module, naming the worker, and fail the consolidation" in {
        val module = withWorkerPerForkGroup(_ => throw new NoSuchMethodError("runTestFuture"))
        failuresOnceRun(module) shouldBe Seq("Could not run worker 0 of fork group 0: java.lang.NoSuchMethodError: runTestFuture")
        module.consolidatedTestResultState.failed shouldBe true
      }
    }

    "starting a worker throws a fatal error" should {
      "rethrow it, attaching it to the module" in {
        val module = withWorkerPerForkGroup(_ => throw new StackOverflowError("stack exhausted"))
        a[StackOverflowError] should be thrownBy module.run()
        exactly(1, module.failures) should include("stack exhausted")
      }
    }
  }

  "Planning a module's work" when {
    "it fails because two fork groups share a folder" should {
      "attach why to the module, without naming the module" in {
        val sharedFolder = SharedFolder(Seq(forkGroupAt(0).forkGroup, forkGroupAt(1).forkGroup), os.sub / "samples.Alpha")
        failuresOnceRun(new InMemoryJvmTestModule(Left(new ForkGroupsShareFolders(Seq(sharedFolder), testClasses = Set.empty)), _ => Nil)) shouldBe
          Seq("Could not run the tests: fork groups 0 and 1 share the folder samples.Alpha")
      }
    }

    "it gives no work" should {
      "not start the module" in {
        val module = new InMemoryJvmTestModule(planOf(0), _ => Nil)
        module.run()
        module.state.duration.startedAt shouldBe None
      }
    }
  }

  "A module" when {
    val notRun = NodeResultState.NotRun(NotRunReason.HaltOnFailure)

    "`scalatest/test` has halted before its work is planned" should {
      "end as not run, without planning its work" in {
        def workPlan = throw new IllegalStateException("the work was planned")
        val module = new InMemoryJvmTestModule(workPlan, _ => Nil, haltOnFirstFailure = SampleHaltOnFirstFailure.alreadyHalted)
        module.run()
        module.state.outcome shouldBe Some(notRun)
      }
    }

    "`scalatest/test` halts while the files of its fork group are written" should {
      "end as not run, without starting a worker" in {
        val haltOnFirstFailure = SampleHaltOnFirstFailure.enabled()
        val module = new InMemoryJvmTestModule(
          planOf(1),
          { _ =>
            haltOnFirstFailure.halt()
            Seq(completedRunWithNoSuite)
          },
          haltOnFirstFailure = haltOnFirstFailure
        )
        module.run()
        (module.state.outcome, module.eventLogFiles) shouldBe ((Some(notRun), Nil))
      }
    }

    "`scalatest/test` halts because the files of one of its fork groups cannot be written" should {
      "fail with only that failure, without starting the other fork group's worker" in {
        val module = moduleWhoseFirstForkGroupsFilesCannotBeWritten(SampleHaltOnFirstFailure.enabled())
        failuresOnceRun(module) shouldBe Seq("Could not write the files of fork group 0: java.lang.IllegalStateException: disk full")
        (module.state.failed, module.eventLogFiles) shouldBe ((true, Nil))
      }
    }
  }

  "A module that gives no test result" when {
    def moduleWhoseWorkersReportNoTest(runArguments: RunArguments): InMemoryJvmTestModule =
      new InMemoryJvmTestModule(planOf(1), _ => Seq(completedRunWithNoSuite), runArguments)

    "its workers ran and reported no test, and the command's arguments filter which tests run" should {
      "have the outcome no tests matched" in {
        val module = moduleWhoseWorkersReportNoTest(InMemoryJvmTestModule.filteredByCommand)
        module.run()
        module.state.outcome shouldBe Some(NodeResultState.NoTestsMatched)
        module.state.failed shouldBe false
      }
    }

    "`scalatest/test` does not start one of the module's test classes because it has halted, and the command's arguments filter which tests run" should {
      "not have the outcome no tests matched" in {
        val haltOnFirstFailure = SampleHaltOnFirstFailure.enabled()
        val haltingWorker: Launch = { file =>
          haltOnFirstFailure.halt()
          completedRunWithNoSuite(file)
        }
        val waitingWork = forkGroupAt(1).copy(testClasses = Seq(TestClassName("samples.Alpha1")))
        val module = new InMemoryJvmTestModule(
          Right(WorkPlan(Seq(forkGroupAt(0), waitingWork))),
          _ => Seq(haltingWorker),
          InMemoryJvmTestModule.filteredByCommand,
          haltOnFirstFailure = haltOnFirstFailure
        )
        module.run()
        module.state.outcome shouldBe None
      }
    }

    "its workers ran and reported no test, and no argument filters which tests run" should {
      "fail, saying so" in {
        failuresOnceRun(moduleWhoseWorkersReportNoTest(InMemoryJvmTestModule.unfiltered)) shouldBe Seq("no tests returned")
      }
    }

    "its workers ran and reported no test, and only its own testArgsDefault filters which tests run" should {
      "fail, naming those arguments" in {
        failuresOnceRun(moduleWhoseWorkersReportNoTest(InMemoryJvmTestModule.filteredByModule)) shouldBe
          Seq("testArgsDefault -w samples returned no tests")
      }
    }

    "one of its workers failed to start or run" should {
      "have only the worker's failure" in {
        val failedWorker: Launch = _ => Future.failed(new IllegalStateException("claim folder missing"))
        failuresOnceRun(withWorkerPerForkGroup(completedRunWithNoSuite, failedWorker)) shouldBe
          Seq("Could not run worker 0 of fork group 1: java.lang.IllegalStateException: claim folder missing")
      }
    }

    "one of its workers failed after the worker's run started" should {
      "have only the worker's failure, on the run" in {
        val failedWorker: Launch = { file =>
          file.append(EventLogs.completedRun)
          Future.failed(new IllegalStateException("claim log unreadable"))
        }
        val module = withWorkerPerForkGroup(failedWorker)
        failuresOnceRun(module) shouldBe empty
        module.state.runs.map(_.failures) shouldBe
          Seq(Seq("Could not run worker 0 of fork group 0: java.lang.IllegalStateException: claim log unreadable"))
      }
    }

    "a line of a worker's event log cannot be decoded" should {
      "have only the failure to read the event log, on the worker's run" in {
        val module = withWorkerPerForkGroup(Launch.writing(EventLogs.runWithUndecodableLine, WorkerExit.WithResult(Vector.empty)))
        failuresOnceRun(module) shouldBe empty
        module.state.runs.map(_.failures) shouldBe Seq(
          Seq("Could not read the event log of worker 0 of fork group 0: org.scalatest.events.MalformedTestEventLogException: no value starts at offset 0, in not an event")
        )
      }
    }

    "one of its workers ran outside the capture of its output" should {
      "have only the worker's failure, on the worker's run" in {
        val module = new InMemoryJvmTestModule(planOf(1), _ => Seq(completedRunWithNoSuite), workerCaptured = false)
        failuresOnceRun(module) shouldBe empty
        module.state.runs.map(_.failures) shouldBe
          Seq(Seq("Worker 0 of fork group 0 ran outside scalatest/test's capture, so its output went to Mill's console"))
      }
    }

    "one of its workers died before the worker's run started" should {
      "have only the worker's failure" in {
        failuresOnceRun(withWorkerPerForkGroup(Launch.exiting(WorkerExit.WithoutResult))) shouldBe
          Seq("Worker 0 of fork group 0 ended before its run started")
      }
    }

  }

  "A module whose workers ended normally without taking two of its test classes" should {
    "have one failure, which names both test classes in alphabetical order" in {
      val notTaken = forkGroupAt(1).copy(testClasses = Seq(TestClassName("samples.Beta1"), TestClassName("samples.Alpha1")))
      val module = new InMemoryJvmTestModule(
        Right(WorkPlan(Seq(forkGroupAt(0), notTaken))),
        work => if (work == notTaken) Nil else Seq(completedRunWithNoSuite)
      )
      failuresOnceRun(module) shouldBe
        Seq("These test classes did not run, because no test worker took them from Mill's test queue: samples.Alpha1, samples.Beta1")
    }
  }

  "A module whose only suite aborted" should {
    "have no failure for giving no test result" in {
      failuresOnceRun(withWorkerPerForkGroup(Launch.writing(runWithAbortedSuite, WorkerExit.WithResult(Vector.empty)))) shouldBe empty
    }
  }

  "`scalatest/test`, halting on failure," when {
    "a module fails only when it ends, because it does not have a test result" should {
      "halt" in {
        val haltOnFirstFailure = SampleHaltOnFirstFailure.enabled()
        val module = new InMemoryJvmTestModule(planOf(1), _ => Seq(completedRunWithNoSuite), haltOnFirstFailure = haltOnFirstFailure)
        module.run()
        (module.state.failed, haltOnFirstFailure.hasHalted) shouldBe ((true, true))
      }
    }

    for (
      (event, lines) <- Seq(
        "a suite that is not in the test structure aborted" -> Seq(EventLogs.suiteAbortedWithoutNode("beforeAll failed")(1)),
        "the run aborted after it completed" -> Seq(EventLogs.runCompleted(1), EventLogs.runAborted("the reporter failed")(2))
      )
    ) {
      s"a worker reports that $event, which does not fail the module" should {
        "not halt" in {
          val haltOnFirstFailure = SampleHaltOnFirstFailure.enabled()
          val eventLog = (EventLogs.runStarted +: lines :+ EventLogs.runEndedCompleted).map(_ + "\n").mkString
          val module = new InMemoryJvmTestModule(
            planOf(1),
            _ => Seq(Launch.writing(eventLog, WorkerExit.WithResult(Vector.empty))),
            runArguments = InMemoryJvmTestModule.filteredByCommand,
            haltOnFirstFailure = haltOnFirstFailure
          )
          module.run()
          (module.state.failed, haltOnFirstFailure.hasHalted) shouldBe ((false, false))
        }
      }
    }

    "a fatal error ends a module just after a worker reports an aborted suite that did not fail the module" should {
      "not halt" in {
        val haltOnFirstFailure = SampleHaltOnFirstFailure.enabled()
        val moduleThread = Thread.currentThread
        val eventAdded = new CountDownLatch(1)
        val workerThatDoesNotExit: Launch = { file =>
          file.append(s"${EventLogs.runStarted}\n${EventLogs.suiteAbortedWithoutNode("beforeAll failed")(1)}\n")
          Promise[WorkerExit]().future
        }
        lazy val module: InMemoryJvmTestModule = new InMemoryJvmTestModule(
          planOf(1),
          _ => Seq(workerThatDoesNotExit),
          beforeWait = { () =>
            eventAdded.await()
            throw new StackOverflowError("stack exhausted")
          },
          haltOnFirstFailure = haltOnFirstFailure,
          afterEventAdded = { event =>
            if (event.canFailNode) {
              eventAdded.countDown()
              // Wait until the module's thread has recorded the fatal error, or is blocked by the lock that this thread holds.
              while (!module.state.failed && moduleThread.getState != Thread.State.BLOCKED) Thread.onSpinWait()
            }
          }
        )
        a[StackOverflowError] should be thrownBy module.run()
        module.awaitEventLogReaders()
        (module.state.failed, haltOnFirstFailure.hasHalted) shouldBe ((true, false))
      }
    }

    "a fatal error ends the reading of a worker's event log, in which every test succeeded" should {
      "halt" in {
        val haltOnFirstFailure = SampleHaltOnFirstFailure.enabled()
        val suite = new SuiteEventLog("samples.Alpha1", tests = Seq("adds"))
        val lines = Seq(
          EventLogs.runStarted,
          suite.structure,
          suite.suiteStarting(1),
          suite.testStarting("adds")(2),
          suite.testSucceeded("adds")(3),
          suite.suiteCompleted(4),
          EventLogs.runEndedCompleted
        )
        var eventsToAdd = lines.size
        val module = new InMemoryJvmTestModule(
          planOf(1),
          _ => Seq(Launch.writing(lines.map(_ + "\n").mkString, WorkerExit.WithResult(Vector.empty))),
          haltOnFirstFailure = haltOnFirstFailure,
          afterEventAdded = { _ =>
            eventsToAdd -= 1
            // An earlier error would leave the run incomplete, which also fails the module.
            if (eventsToAdd == 0) throw new OutOfMemoryError("Java heap space")
          }
        )
        module.run()
        (module.state.failed, haltOnFirstFailure.hasHalted) shouldBe ((true, true))
      }
    }
  }

  "Writing the files of a module's fork groups" when {
    "writing those of the first of two fork groups throws" should {
      "attach what it threw to the module, naming the first fork group, and fail the consolidation" in {
        val module = moduleWhoseFirstForkGroupsFilesCannotBeWritten()
        failuresOnceRun(module) shouldBe Seq("Could not write the files of fork group 0: java.lang.IllegalStateException: disk full")
        module.consolidatedTestResultState.failed shouldBe true
      }

      "run only the second fork group's worker" in {
        val module = moduleWhoseFirstForkGroupsFilesCannotBeWritten()
        module.run()
        module.state.runs.flatMap(_.worker).map(_.forkGroup) shouldBe Seq(forkGroupAt(1).forkGroup)
      }
    }
  }
}
