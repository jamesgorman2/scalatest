package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.nio.file.Path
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

  private final case class SampleJvmModule(forkGroups: Seq[Seq[SampleSuite]], scalaTestArguments: Seq[String], launcher: SampleWorkerLauncher)

  private val clock = new TickingClock
  private val modules = mutable.LinkedHashMap.empty[ModuleName, SampleJvmModule]
  private val consoleLines = mutable.Buffer.empty[String]

  val eventLogs: InMemoryEventLogFiles = new InMemoryEventLogFiles

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  val testCommand: TestCommandUnderTest = new TestCommandUnderTest(build, outputFiles.targetAt, now = () => clock.now())

  /** The lines that Mill's test loggers write to Mill's console, outside the test command's output. */
  def console: Seq[String] = consoleLines.toSeq

  /** The test command's result and the JSON output it writes, where it is invoked as `mill scalatest/test <module> -fJ <report>`. */
  def runWithJsonOutput(module: ModuleName): SampleJvmModules.RunWithJsonOutput = {
    val report = "report.json"
    val result = testCommand.execute(module.value, "-fJ", outputFiles.pathOf(report).toString)
    SampleJvmModules.RunWithJsonOutput(result, outputFiles.text(report))
  }

  /** Adds a module whose one fork group holds every suite. */
  def add(module: ModuleName, suites: Seq[SampleSuite], scalaTestArguments: Seq[String] = Nil): Unit =
    addModule(module, Seq(suites), scalaTestArguments)

  def addInForkGroups(module: ModuleName, forkGroups: Seq[Seq[SampleSuite]]): Unit = addModule(module, forkGroups, Nil)

  def launcherOf(module: ModuleName): SampleWorkerLauncher = sampleModule(module).launcher

  def folderOf(module: ModuleName): Path = TestCommandUnderTest.modulesFolder.resolve(module.value)

  /** The module's tests run into a consolidation that has then ended, with no class glob and no ScalaTest argument. */
  def consolidationAfterRunning(module: ModuleName): ConsolidationUnderTest = {
    val consolidationUnderTest = new ConsolidationUnderTest(() => clock.now())
    moduleRun(module, RunArguments.from(Nil, Nil), Nil, folderOf(module)).execute(consolidationUnderTest.consolidation)
    consolidationUnderTest.consolidation.end()
    consolidationUnderTest
  }

  private def addModule(module: ModuleName, forkGroups: Seq[Seq[SampleSuite]], scalaTestArguments: Seq[String]): Unit = {
    val launcher = new SampleWorkerLauncher(forkGroups.flatten.distinctBy(_.className), eventLogs, () => clock.now(), folderOf(module), line => consoleLines += line)
    modules(module) = SampleJvmModule(forkGroups, scalaTestArguments, launcher)
  }

  private def sampleModule(module: ModuleName): SampleJvmModule =
    modules.getOrElse(module, throw new IllegalArgumentException(s"the build has no module ${module.value}"))

  private def build: TestCommandBuild[Unit] =
    new TestCommandBuild[Unit] {

      /** A stub of the modules added so far. */
      private def stub: StubTestCommandBuild = new StubTestCommandBuild(
        modules.keys.map(module => jvmModule(module.value)).toSeq,
        checks = modules.view.mapValues(module => StubTestCommandBuild.runnableCheck.copy(testArgsDefault = module.scalaTestArguments)).toMap,
        selection = StubTestCommandBuild.modulesTheSelectorsName
      )

      def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = stub.select(moduleSelectors)

      def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = stub.check(modules)

      def run(modules: Seq[RunnableModule[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
        modules.foreach(module => moduleRun(module.name, module.runArguments, classGlobs, module.folder).execute(consolidation))
        _ => None
      }

      def allowingWritesAnywhere[A](write: => A): A = stub.allowingWritesAnywhere(write)
    }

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

private[mill] object SampleJvmModules {

  final case class RunWithJsonOutput(result: Either[TestCommandFailure, Unit], text: String) {

    lazy val json: JsonOutputRoot = JsonOutputRoot.read(text)
  }
}
