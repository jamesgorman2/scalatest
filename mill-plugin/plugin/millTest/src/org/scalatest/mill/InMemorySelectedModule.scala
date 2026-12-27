package org.scalatest.mill

import java.nio.charset.StandardCharsets
import mill.api.Result
import mill.api.Task
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.mill.arguments.RunArguments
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

/**
 * A test class, which runs its tests, then its scopes, then its nested suites.
 *
 * @param tests   the names of the class's tests outside the scopes, in order. The test that steps a worker decides how each
 *                one ends.
 * @param wrapper the class name of the wrapper suite that runs the class's tests, where the class has the annotation
 *                `WrapWith`
 */
private[mill] final case class InMemoryTestClass(
    name: TestClassName,
    tests: Seq[TestName],
    scopes: Seq[ScopeOfTests] = Nil,
    nestedSuites: Seq[NestedSuite] = Nil,
    wrapper: Option[TestClassName] = None
)

/**
 * A JVM test module of an in-memory build.
 *
 * @param forkGroups              the test classes of each of the module's fork groups
 * @param jobs                    the most test workers that a fork group has. A module that sets `testBatchFrameworkTasks`
 *                                has one for each fork group.
 * @param testBatchFrameworkTasks whether each worker is given all its test classes at once, or takes them one at a time
 * @param discoveryError          what test discovery throws, if anything
 * @param scalaTestDependency     the ScalaTest that the module depends on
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

/** A module of an in-memory build that `scalatest/test` is running on, with the tasks and test workers that a test steps. */
private[mill] final class InMemorySelectedModule(module: InMemoryTestModule, settings: SelectedModule.Settings, threads: SteppedThreads)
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

  private var exitsToRecord: Int = 0

  def hasCompiled: Boolean = threads.locked(isCompiled)

  /** The task that runs the module's tests. It exists once the checks have found that the module can run. */
  def testRun: Task[Unit] = threads.locked(latestTestRun).getOrElse(throw new IllegalStateException(s"${ name.value } has no task that runs its tests"))

  /** The module's test workers, by fork group and then by index. There are none until `testRun` has launched them. */
  def testWorkers: Seq[InMemoryTestWorker] = threads.locked(workers)

  def testClassesStarted: Seq[TestClassName] = testWorkers.flatMap(_.testClassesStarted)

  def testClassesTaken: Set[TestClassName] = testWorkers.flatMap(_.testClassesTaken).toSet

  def workerRunning(testClass: TestClassName): InMemoryTestWorker =
    testWorkers.find(_.testClassRunning.contains(testClass)).getOrElse(throw new IllegalStateException(s"no test worker is running ${ testClass.value }"))

  private final class Runnable(runArguments: RunArguments) extends RunnableModule {

    def name: ModuleName = InMemorySelectedModule.this.name

    def tasks: Seq[Task[?]] = InMemorySelectedModule.this.tasks

    val outputDirectory: os.Path = settings.moduleTestOutputRoot / name.value

    def testRun(consolidation: ConsolidationStateBuilder, hasHalted: () => Boolean): Task[Unit] = {
      val task: Task[Unit] = Task.Anon {
        compile()
        runTests(consolidation, runArguments, outputDirectory, hasHalted)
      }
      threads.locked { latestTestRun = Some(task) }
      task
    }
  }

  private def runTests(
      consolidation: ConsolidationStateBuilder,
      runArguments: RunArguments,
      outputDirectory: os.Path,
      hasHalted: () => Boolean
  ): Result[Unit] = {
    new JvmTestModuleRunner(
      moduleName = name,
      consolidation = consolidation,
      workPlanner = _ => module.discoveryError.fold(Right(workPlan))(throw _),
      workerProvider = workerProviderFor(_, outputDirectory),
      runArguments = runArguments,
      workerCharset = StandardCharsets.UTF_8,
      eventLogReader = (file, addRun) => {
        val worker = workerIn(file / os.up)
        worker.eventLog.reader(addRun, hasExited = () => worker.hasExited)
      },
      awaitExit = nextToExit => {
        threads.waitUntil(exitsToRecord > 0)
        threads.locked { exitsToRecord -= 1 }
        nextToExit()
      },
      hasHalted = hasHalted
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

  private def workerProviderFor(plan: WorkPlan, outputDirectory: os.Path): WorkerProvider =
    if (module.testBatchFrameworkTasks) new InMemoryWorkerProvider.Batch(outputDirectory, newWorker)
    else new InMemoryWorkerProvider.Queue(plan, outputDirectory, module.jobs, newWorker)

  private def newWorker(id: Worker, workerDirectory: os.Path, source: TestClassSource): InMemoryTestWorker = {
    val worker = new InMemoryTestWorker(
      id,
      workerDirectory,
      source,
      testClassNamed,
      haltsOnFailure = settings.haltOnFailure,
      threads,
      onExit = () => threads.locked { exitsToRecord += 1 }
    )
    threads.locked { workers :+= worker }
    worker
  }

  private def workerIn(workerDirectory: os.Path): InMemoryTestWorker =
    testWorkers.find(_.directory == workerDirectory).getOrElse(throw new IllegalArgumentException(s"$workerDirectory is not a worker's folder"))

  private def testClassNamed(name: TestClassName): InMemoryTestClass =
    module.forkGroups.flatten.find(_.name == name).getOrElse(throw new IllegalArgumentException(s"${ name.value } is not a test class of the module"))
}
