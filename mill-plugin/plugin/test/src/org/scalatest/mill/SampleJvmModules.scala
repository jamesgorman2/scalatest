package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.RecordingTestCommandBuild.jvmModule
import scala.collection.mutable
import scala.concurrent.duration.DurationInt

/**
 * A build's JVM test modules, each holding sample suites and run as the test command runs one: by a `JvmTestModuleRun`
 * over Mill's test discovery and test workers, in memory. Every module runs without test parallelism, and every time
 * the run and its workers read comes from one clock. Clearing a module's folder deletes the event logs in it. A module
 * added again replaces the module of that name, for the test command's next run.
 */
private[mill] final class SampleJvmModules {

  private final case class SampleJvmModule(forkGroups: Seq[Seq[SampleSuite]], scalaTestArguments: Seq[String], launcher: SampleWorkerLauncher)

  private val clock = new TickingClock
  private val modules = mutable.LinkedHashMap.empty[ModuleName, SampleJvmModule]
  private val consoleLines = mutable.Buffer.empty[String]

  val eventLogs: InMemoryEventLogFiles = new InMemoryEventLogFiles

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  val testCommand: TestCommandUnderTest = new TestCommandUnderTest(build, outputFiles.targetAt, clearedModuleFolder, () => clock.now())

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
    jvmTestModuleRun(module, RunArguments.from(Nil, Nil), Nil, folderOf(module)).execute(consolidationUnderTest.consolidation)
    consolidationUnderTest.end()
    consolidationUnderTest
  }

  private def clearedModuleFolder(module: ModuleName): Path = {
    eventLogs.deleteInside(folderOf(module))
    folderOf(module)
  }

  private def addModule(module: ModuleName, forkGroups: Seq[Seq[SampleSuite]], scalaTestArguments: Seq[String]): Unit = {
    val launcher = new SampleWorkerLauncher(forkGroups.flatten.distinctBy(_.className), eventLogs, () => clock.now(), folderOf(module), line => consoleLines += line)
    modules(module) = SampleJvmModule(forkGroups, scalaTestArguments, launcher)
  }

  private def sampleModule(module: ModuleName): SampleJvmModule =
    modules.getOrElse(module, throw new IllegalArgumentException(s"the build has no module ${module.value}"))

  /** A build that selects and checks the modules added so far, when it is asked to, and runs each by its `JvmTestModuleRun`, inside the module's run. */
  private def build: TestCommandBuild[Unit] =
    new ForwardingTestCommandBuild(
      new RecordingTestCommandBuild(
        modules.keys.map(module => jvmModule(module.value)).toSeq,
        checks = modules.view.mapValues(module => RecordingTestCommandBuild.runnableCheck.copy(testArgsDefault = module.scalaTestArguments)).toMap
      )
    ) {

      override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
        moduleRuns.foreach { moduleRun =>
          val module = moduleRun.module
          moduleRun.enter(jvmTestModuleRun(module.name, module.runArguments, classGlobs, module.folder).execute(consolidation))
        }
        _ => None
      }
    }

  private def jvmTestModuleRun(module: ModuleName, runArguments: RunArguments, classGlobs: Seq[ClassGlob], folder: Path): JvmTestModuleRun = {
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
