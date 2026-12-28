package org.scalatest.mill

import java.nio.charset.StandardCharsets
import mill.api.Result
import mill.api.Task
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.mill.arguments.RunArguments
import org.scalatest.mill.modules.ModuleCheck
import org.scalatest.mill.modules.NotTestModuleReason
import org.scalatest.mill.modules.RunnableModule
import org.scalatest.mill.modules.SelectedModule
import org.scalatest.mill.modules.dependencies.ResolvedDependency
import org.scalatest.mill.workers.HaltOnFirstFailure
import org.scalatest.mill.workers.JvmTestModuleRunner
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkerProvider

/**
 * A test class that runs its tests, then its scopes, then its nested suites.
 *
 * @param tests   the names of the tests that are not in a scope, in order
 * @param wrapper the class name of the wrapper suite that runs the class's tests, if the class has the annotation `WrapWith`
 */
private[mill] final case class InMemoryTestClass(
    name: TestClassName,
    tests: Seq[TestName],
    scopes: Seq[TestScope] = Nil,
    nestedSuites: Seq[NestedSuite] = Nil,
    wrapper: Option[TestClassName] = None
)

/**
 * A JVM test module of an in-memory build.
 *
 * @param forkGroups              the test classes of each of the module's fork groups
 * @param jobs                    the maximum number of test workers for each fork group. If `testBatchFrameworkTasks` is
 *                                true, each fork group has exactly one.
 * @param testBatchFrameworkTasks if true, each worker receives all its test classes at once. Otherwise, it takes them one at a
 *                                time.
 * @param discoveryError          the error that test discovery throws, if any
 */
private[mill] final case class InMemoryTestModule(
    name: ModuleName,
    forkGroups: Seq[Seq[InMemoryTestClass]],
    jobs: Int = 1,
    testBatchFrameworkTasks: Boolean = false,
    discoveryError: Option[Throwable] = None,
    scalaTestDependency: ResolvedDependency = ResolvedDependency.pluginScalaTestVersion
)

private[mill] object InMemoryTestModule {

  def withOneTestClass(name: ModuleName, testClass: TestClassName): InMemoryTestModule =
    InMemoryTestModule(name, forkGroups = Seq(Seq(InMemoryTestClass(testClass, tests = Seq("the first test", "the second test").map(TestName(_))))))
}

/** A selected module of an in-memory build. The test controls its tasks and its test workers. */
private[mill] final class InMemorySelectedModule(module: InMemoryTestModule, settings: SelectedModule.Settings, threads: InMemoryBuildThreads)
    extends SelectedModule {

  val name: ModuleName = module.name

  val isJvm: Boolean = true

  val compile: Task[Unit] = Task.Anon { threads.locked { isCompiled = true } }

  val check: Task[Either[Seq[NotTestModuleReason], RunnableModule]] =
    Task.Anon {
      ModuleCheck(testArgsDefault = Nil, runtimeDependencies = Set(module.scalaTestDependency))
        .runArguments(name, settings.testArguments)
        .map(new Runnable(_))
    }

  val tasks: Seq[Task[?]] = Seq(check, compile)

  private var isCompiled: Boolean = false

  private var latestTestRun: Option[Task[Unit]] = None

  private var workers: Vector[InMemoryTestWorker] = Vector.empty

  private var unrecordedExits: Int = 0

  def hasCompiled: Boolean = threads.locked(isCompiled)

  /** The task that runs the module's tests. It exists only after the checks find that the module can run. */
  def testRun: Task[Unit] = threads.locked(latestTestRun).getOrElse(throw new IllegalStateException(s"${ name.value } has no task that runs its tests"))

  /** The module's test workers, ordered by fork group and then by index. Empty until `testRun` launches them. */
  def testWorkers: Seq[InMemoryTestWorker] = threads.locked(workers)

  def testClassesStarted: Seq[TestClassName] = testWorkers.flatMap(_.testClassesStarted)

  def testClassesTaken: Set[TestClassName] = testWorkers.flatMap(_.testClassesTaken).toSet

  def workerRunning(testClass: TestClassName): InMemoryTestWorker =
    testWorkers.find(_.testClassRunning.contains(testClass)).getOrElse(throw new IllegalStateException(s"no test worker is running ${ testClass.value }"))

  private final class Runnable(runArguments: RunArguments) extends RunnableModule {

    def name: ModuleName = InMemorySelectedModule.this.name

    def tasks: Seq[Task[?]] = InMemorySelectedModule.this.tasks

    val moduleDirectory: os.Path = settings.moduleTestOutputRoot / name.value

    def testRun(consolidation: ConsolidatedTestResultStateBuilder, haltOnFirstFailure: HaltOnFirstFailure): Task[Unit] = {
      val task: Task[Unit] = Task.Anon {
        compile()
        runTests(consolidation, runArguments, moduleDirectory, haltOnFirstFailure)
      }
      threads.locked { latestTestRun = Some(task) }
      task
    }
  }

  private def runTests(
      consolidation: ConsolidatedTestResultStateBuilder,
      runArguments: RunArguments,
      moduleDirectory: os.Path,
      haltOnFirstFailure: HaltOnFirstFailure
  ): Result[Unit] = {
    new JvmTestModuleRunner(
      moduleName = name,
      consolidation = consolidation,
      workPlanner = _ => module.discoveryError.fold(Right(workPlan))(throw _),
      workerProvider = workerProviderFor(_, moduleDirectory),
      runArguments = runArguments,
      workerCharset = StandardCharsets.UTF_8,
      eventLogReader = (file, addRun, addEvent) => {
        val worker = workerIn(file / os.up)
        worker.eventLog.newReader(addRun, hasExited = () => worker.hasExited, addEvent)
      },
      awaitExit = awaitNextExit => {
        threads.waitUntil(unrecordedExits > 0)
        threads.locked { unrecordedExits -= 1 }
        awaitNextExit()
      },
      haltOnFirstFailure = haltOnFirstFailure
    ).run()
    SelectedModule.finishTestRun(name, consolidation, settings.progressWriters)
  }

  private def workPlan: WorkPlan = InMemoryWorkerProvider.planOf(module.forkGroups.map(_.map(_.name)))

  private def workerProviderFor(plan: WorkPlan, moduleDirectory: os.Path): WorkerProvider =
    if (module.testBatchFrameworkTasks) new InMemoryWorkerProvider.Batch(moduleDirectory, createWorker)
    else new InMemoryWorkerProvider.Queue(plan, moduleDirectory, module.jobs, createWorker)

  private def createWorker(id: Worker, workerDirectory: os.Path, source: TestClassSource): InMemoryTestWorker = {
    val worker = new InMemoryTestWorker(
      id,
      workerDirectory,
      source,
      testClassNamed,
      haltOnFailure = settings.haltOnFailure,
      threads,
      onExit = () => threads.locked { unrecordedExits += 1 }
    )
    threads.locked { workers :+= worker }
    worker
  }

  private def workerIn(workerDirectory: os.Path): InMemoryTestWorker =
    testWorkers.find(_.directory == workerDirectory).getOrElse(throw new IllegalArgumentException(s"$workerDirectory is not a worker's folder"))

  private def testClassNamed(name: TestClassName): InMemoryTestClass =
    module.forkGroups.flatten.find(_.name == name).getOrElse(throw new IllegalArgumentException(s"${ name.value } is not a test class of the module"))
}
