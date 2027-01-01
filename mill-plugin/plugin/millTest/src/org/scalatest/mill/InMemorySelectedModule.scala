package org.scalatest.mill

import java.nio.charset.StandardCharsets
import mill.api.Result
import mill.api.Task
import org.scalatest.consolidation.ForkGroup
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
import org.scalatest.mill.workers.TestDiscovery
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkPlanner
import org.scalatest.mill.workers.WorkerProvider

/**
 * A test class that runs its tests, then its scopes, then its nested suites.
 *
 * @param wrapper        the class name of the wrapper suite that runs the class's tests, if the class has the annotation
 *                       `WrapWith`
 * @param isDiscoverable false if the class has the annotation `DoNotDiscover`
 * @param ignoredTests   those of `tests` that the class marks as ignored
 */
private[mill] final case class InMemoryTestClass(
    name: TestClassName,
    tests: Seq[TestName],
    scopes: Seq[TestScope] = Nil,
    nestedSuites: Seq[NestedSuite] = Nil,
    wrapper: Option[TestClassName] = None,
    isDiscoverable: Boolean = true,
    ignoredTests: Set[TestName] = Set.empty
)

private[mill] object InMemoryTestClass {

  def withOneTest(name: TestClassName): InMemoryTestClass = InMemoryTestClass(name, tests = Seq(TestName("the only test")))

  def withNumberedTests(name: TestClassName, testCount: Int): InMemoryTestClass =
    InMemoryTestClass(name, tests = (1 to testCount).map(number => TestName(s"test $number")))
}

/**
 * @param jobs                    the maximum number of test workers for each fork group. If `testBatchFrameworkTasks` is
 *                                true, each fork group has exactly one.
 * @param testBatchFrameworkTasks if true, each worker receives all its test classes at once. Otherwise, it takes them one at a
 *                                time.
 * @param forkGroupNotWritten     the fork group whose files cannot be written, if there is one
 */
private[mill] final case class InMemoryTestModule(
    name: ModuleName,
    forkGroups: Seq[Seq[InMemoryTestClass]],
    jobs: Int = 1,
    testBatchFrameworkTasks: Boolean = false,
    discoveryError: Option[Throwable] = None,
    forkGroupNotWritten: Option[ForkGroup] = None,
    scalaTestDependency: ResolvedDependency = ResolvedDependency.pluginScalaTestVersion
)

private[mill] object InMemoryTestModule {

  def withOneTestClass(name: ModuleName, testClass: TestClassName): InMemoryTestModule =
    InMemoryTestModule(name, forkGroups = Seq(Seq(InMemoryTestClass(testClass, tests = Seq("the first test", "the second test").map(TestName(_))))))
}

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

  private var errorInMillsProcess: Option[Throwable] = None

  def hasCompiled: Boolean = threads.locked(isCompiled)

  def testRun: Task[Unit] = threads.locked(latestTestRun).getOrElse(throw new IllegalStateException(s"${ name.value } has no task that runs its tests"))

  /** Ordered by fork group and then by index. */
  def testWorkers: Seq[InMemoryTestWorker] = threads.locked(workers)

  def testClassesStarted: Seq[TestClassName] = testWorkers.flatMap(_.testClassesStarted)

  def assignedTestClasses: Set[TestClassName] = testWorkers.flatMap(_.assignedTestClasses).toSet

  def workerRunning(testClass: TestClassName): InMemoryTestWorker =
    testWorkers.find(_.testClassRunning.contains(testClass)).getOrElse(throw new IllegalStateException(s"no test worker is running ${ testClass.value }"))

  /** Throws an error in the task that runs the module's tests, which must be waiting for a test worker to exit. */
  def failWhileWaitingForAWorker(error: Throwable): Unit = {
    threads.locked { errorInMillsProcess = Some(error) }
    threads.awaitIdle()
  }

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
      workPlanner = new WorkPlanner.Impl(
        testForkGrouping = module.forkGroups.map(_.map(_.name)),
        suiteMatchers = runArguments.suiteMatchers,
        testDiscovery = module.discoveryError.map[TestDiscovery](error => _ => throw error),
        filesystemIgnoresCase = false
      ),
      workerProvider = workerProviderFor(_, moduleDirectory),
      runArguments = runArguments,
      workerCharset = StandardCharsets.UTF_8,
      eventLogReader = (file, addRun, addEvent) => {
        val worker = workerIn(file / os.up)
        worker.eventLog.newReader(addRun, hasExited = () => worker.hasExited, addEvent)
      },
      awaitExit = awaitNextExit => {
        threads.waitUntil(unrecordedExits > 0 || errorInMillsProcess.nonEmpty)
        threads.locked {
          errorInMillsProcess.foreach(throw _)
          unrecordedExits -= 1
        }
        awaitNextExit()
      },
      haltOnFirstFailure = haltOnFirstFailure
    ).run()
    SelectedModule.finishTestRun(name, consolidation)
  }

  private def workerProviderFor(plan: WorkPlan, moduleDirectory: os.Path): WorkerProvider = {
    val provider =
      if (module.testBatchFrameworkTasks) new InMemoryWorkerProvider.Batch(moduleDirectory, createWorker)
      else new InMemoryWorkerProvider.Queue(plan, moduleDirectory, module.jobs, createWorker)
    work => if (module.forkGroupNotWritten.contains(work.forkGroup)) throw new IllegalStateException("disk full") else provider.workersFor(work)
  }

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
