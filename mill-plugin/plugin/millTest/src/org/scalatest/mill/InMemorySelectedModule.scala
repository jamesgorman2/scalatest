package org.scalatest.mill

import java.nio.charset.StandardCharsets
import mill.api.Result
import mill.api.Task
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.mill.arguments.RunArguments
import org.scalatest.mill.eventlog.EventLogReader
import org.scalatest.mill.modules.ModuleCheck
import org.scalatest.mill.modules.NotTestModuleReason
import org.scalatest.mill.modules.RunnableModule
import org.scalatest.mill.modules.SelectedModule
import org.scalatest.mill.modules.dependencies.ResolvedDependency
import org.scalatest.mill.modules.moduleNamed
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.JvmTestModuleRunner
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkerProvider
import scala.concurrent.duration.DurationInt

/** @param tests the names of the class's tests, in order. The test that steps a worker decides how each one ends. */
private[mill] final case class InMemoryTestClass(name: TestClassName, tests: Seq[String])

/**
 * A JVM test module of an in-memory build.
 *
 * @param forkGroups              the test classes of each of the module's fork groups
 * @param jobs                    the most test workers that a fork group has. A module that sets `testBatchFrameworkTasks`
 *                                has one for each fork group.
 * @param testBatchFrameworkTasks whether each worker is given all its test classes at once, or takes them one at a time
 */
private[mill] final case class InMemoryTestModule(
    name: ModuleName,
    forkGroups: Seq[Seq[InMemoryTestClass]],
    jobs: Int = 1,
    testBatchFrameworkTasks: Boolean = false
)

/** A module of an in-memory build that `scalatest/test` is running on, with the tasks and test workers that a test steps. */
private[mill] final class InMemorySelectedModule(module: InMemoryTestModule, settings: SelectedModule.Settings, threads: SteppedThreads)
    extends SelectedModule {

  val name: ModuleName = module.name

  val isJvm: Boolean = true

  val compile: Task[Unit] = Task.Anon(())

  val check: Task[Either[Seq[NotTestModuleReason], RunnableModule]] =
    Task.Anon {
      ModuleCheck(testArgsDefault = Nil, runtimeDependencies = Set(ResolvedDependency.pluginScalaTestVersion))
        .runArguments(name, settings.testArguments)
        .map(new Runnable(_))
    }

  val tasks: Seq[Task[?]] = Seq(check, compile)

  val directory: os.Path = settings.moduleTestOutputRoot / name.value

  private var latestTestRun: Option[Task[Unit]] = None

  private var workers: Vector[InMemoryTestWorker] = Vector.empty

  private var exitsToRecord: Int = 0

  /** The task that runs the module's tests. It exists once the checks have found that the module can run. */
  def testRun: Task[Unit] = threads.change(latestTestRun).getOrElse(throw new IllegalStateException(s"${ name.value } has no task that runs its tests"))

  /** The module's test workers, by fork group and then by index. There are none until `testRun` has launched them. */
  def testWorkers: Seq[InMemoryTestWorker] = threads.change(workers)

  /** The test classes that the module's test workers have started. */
  def testClassesStarted: Seq[TestClassName] = testWorkers.flatMap(_.testClassesStarted)

  private final class Runnable(runArguments: RunArguments) extends RunnableModule {

    def name: ModuleName = InMemorySelectedModule.this.name

    def tasks: Seq[Task[?]] = InMemorySelectedModule.this.tasks

    def testRun(consolidation: ConsolidationStateBuilder): Task[Unit] = {
      val task: Task[Unit] = Task.Anon {
        compile()
        runTests(consolidation, runArguments)
      }
      threads.change { latestTestRun = Some(task) }
      task
    }
  }

  private def runTests(consolidation: ConsolidationStateBuilder, runArguments: RunArguments): Result[Unit] = {
    new JvmTestModuleRunner(
      moduleName = name,
      consolidation = consolidation,
      workPlanner = _ => Right(workPlan),
      workerProvider = _ => workerProvider,
      runArguments = runArguments,
      workerCharset = StandardCharsets.UTF_8,
      eventLogReader = (file, addRun) => {
        val worker = workerIn(file / os.up)
        new EventLogReader(worker.eventLog, addRun, hasExited = _ => worker.hasExited, pollInterval = 1.millis)
      },
      awaitExit = nextToExit => {
        threads.waitUntil(exitsToRecord > 0)
        threads.change { exitsToRecord -= 1 }
        nextToExit()
      }
    ).run()
    settings.progressWriters.write(consolidation.state)
    if (consolidation.state.moduleNamed(name).exists(_.failed)) Result.Failure(s"the tests of ${ name.value } failed")
    else Result.Success(())
  }

  private def workPlan: WorkPlan =
    WorkPlan(module.forkGroups.zipWithIndex.map { (testClasses, position) =>
      val folder = if (module.forkGroups.size == 1) os.sub else os.sub / s"group-$position"
      ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(position, module.forkGroups.size), folder, testClasses.map(_.name))
    })

  private def workerProvider: WorkerProvider =
    if (module.testBatchFrameworkTasks) new InMemoryWorkerProvider.Batch(directory, newWorker)
    else new InMemoryWorkerProvider.Queue(directory, module.jobs, newWorker)

  private def newWorker(id: Worker, workerDirectory: os.Path, source: TestClassSource): InMemoryTestWorker = {
    val worker = new InMemoryTestWorker(id, workerDirectory, source, testsOf, threads, onExit = () => threads.change { exitsToRecord += 1 })
    threads.change { workers :+= worker }
    worker
  }

  private def workerIn(workerDirectory: os.Path): InMemoryTestWorker =
    testWorkers.find(_.directory == workerDirectory).getOrElse(throw new IllegalArgumentException(s"$workerDirectory is not a worker's folder"))

  private def testsOf(testClass: TestClassName): Seq[String] =
    module.forkGroups.flatten.find(_.name == testClass).fold(Nil)(_.tests)
}
