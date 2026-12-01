package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.StubTestCommandBuild.jvmModule
import scala.collection.mutable
import scala.concurrent.duration.DurationInt

/**
 * A build's JVM test modules, each holding sample suites and run as the test command runs one: by a `JvmTestModuleRun`
 * over Mill's test discovery and test workers, in memory. Every module runs without test parallelism, and every time
 * the run and its workers read comes from one clock.
 */
private[mill] final class SampleJvmModules {

  private final case class SampleJvmModule(forkGroups: Seq[Seq[SampleSuite]], launcher: SampleWorkerLauncher)

  private val clock = new TickingClock
  private val modules = mutable.LinkedHashMap.empty[ModuleName, SampleJvmModule]

  val eventLogs: InMemoryEventLogFiles = new InMemoryEventLogFiles

  def now(): Instant = clock.now()

  /** Adds a module whose fork groups hold the suites given, which by default are one fork group holding every suite. */
  def add(module: String, suites: Seq[SampleSuite], forkGroups: Option[Seq[Seq[SampleSuite]]] = None): Unit = {
    val launcher = new SampleWorkerLauncher(suites, eventLogs, () => clock.now(), folderOf(module))
    modules(ModuleName(module)) = SampleJvmModule(forkGroups.getOrElse(Seq(suites)), launcher)
  }

  def launcherOf(module: String): SampleWorkerLauncher = sampleModule(ModuleName(module)).launcher

  def folderOf(module: String): Path = TestCommandUnderTest.modulesFolder.resolve(module)

  /** Runs the module's tests into the consolidation, with no class glob and no ScalaTest argument. */
  def run(module: String, consolidation: Consolidation): Unit =
    moduleRun(ModuleName(module), RunArguments.from(Nil, Nil), Nil, folderOf(module)).execute(consolidation)

  /** The build the test command runs in, which selects the modules its selectors name and runs each one's tests. */
  def build: TestCommandBuild[Unit] =
    new TestCommandBuild[Unit] {

      private val stub = new StubTestCommandBuild(modules.keys.map(module => jvmModule(module.value)).toSeq, selection = StubTestCommandBuild.modulesTheSelectorsName)

      def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = stub.select(moduleSelectors)

      def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = stub.check(modules)

      def run(modules: Seq[RunnableModule[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
        modules.foreach(module => moduleRun(module.name, module.runArguments, classGlobs, module.folder).execute(consolidation))
        _ => None
      }

      def allowingWritesAnywhere[A](write: => A): A = stub.allowingWritesAnywhere(write)
    }

  private def sampleModule(module: ModuleName): SampleJvmModule = modules.getOrElse(module, throw new IllegalArgumentException(s"the build has no module ${module.value}"))

  private def moduleRun(module: ModuleName, runArguments: RunArguments, classGlobs: Seq[ClassGlob], folder: Path): JvmTestModuleRun = {
    val sample = sampleModule(module)
    new JvmTestModuleRun(
      module,
      JvmTestModuleRun.WorkerSettings(sample.forkGroups.map(_.map(_.className)), testBatchFrameworkTasks = false, testParallelism = false, jobs = 1),
      runArguments,
      classGlobs,
      folder,
      sample.launcher,
      StandardCharsets.UTF_8,
      eventLogs.at,
      _ => true,
      1.millis,
      _ => Right(false)
    )
  }
}
