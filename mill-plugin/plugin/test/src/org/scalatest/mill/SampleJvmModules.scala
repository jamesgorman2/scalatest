package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.RecordingTestCommandBuild.jvmModule
import scala.collection.mutable
import scala.concurrent.duration.DurationInt

/**
 * A build's JVM test modules, each holding sample suites and run as `scalatest/test` runs one: by a `JvmTestModuleRun`
 * over Mill's test discovery and test workers, in memory. Every module runs without test parallelism, and every time
 * the run and its workers read comes from one clock. Clearing a module's folder deletes the event logs in it. A module
 * added again replaces the module of that name, for the next evaluation of `scalatest/test`.
 */
private[mill] final class SampleJvmModules {

  private final case class SampleJvmModule(forkGroups: Seq[Seq[SampleSuite]], scalaTestArguments: Seq[String], launcher: SampleWorkerLauncher)

  private val clock = new TickingClock
  private val modules = mutable.LinkedHashMap.empty[ModuleName, SampleJvmModule]
  private val consoleLines = mutable.Buffer.empty[String]

  val eventLogs: InMemoryEventLogFiles = new InMemoryEventLogFiles

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  val testCommand: TestCommandUnderTest = new TestCommandUnderTest(build, outputFiles.targetAt, clearedModuleFolder, () => clock.now())

  /** The lines that Mill's test loggers write to Mill's console, outside `scalatest/test`'s output. */
  def console: Seq[String] = consoleLines.toSeq

  /** `scalatest/test`'s result and the JSON output it writes, where it is invoked as `mill scalatest/test <module> -fJ <report>`. */
  def evaluateWithJsonOutput(module: ModuleName): SampleJvmModules.EvaluationWithJsonOutput = {
    val report = "report.json"
    val result = testCommand.execute(module.value, "-fJ", outputFiles.pathOf(report).toString)
    SampleJvmModules.EvaluationWithJsonOutput(result, outputFiles.text(report))
  }

  /** Adds a module whose one fork group holds every suite. */
  def add(module: ModuleName, suites: Seq[SampleSuite], scalaTestArguments: Seq[String] = Nil): Unit =
    addModule(module, Seq(suites), scalaTestArguments)

  def addInForkGroups(module: ModuleName, forkGroups: Seq[Seq[SampleSuite]]): Unit = addModule(module, forkGroups, Nil)

  def launcherOf(module: ModuleName): SampleWorkerLauncher = sampleModule(module).launcher

  def folderOf(module: ModuleName): Path = TestCommandUnderTest.modulesFolder.resolve(module.value)

  /** The module's tests run into a consolidation that has then ended, without a class glob or a ScalaTest argument. */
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
    modules.getOrElse(module, throw new IllegalArgumentException(s"the build does not have the module ${module.value}"))

  /** A build that selects and checks the modules added so far, and runs each module's `JvmTestModuleRun` inside its `ModuleRun`. */
  private def build: TestCommandBuild[Unit] =
    new ForwardingTestCommandBuild(
      new RecordingTestCommandBuild(
        modules.keys.map(module => jvmModule(module.value)).toSeq,
        checks = modules.view.mapValues(module => RecordingTestCommandBuild.runnableCheck.copy(testArgsDefault = module.scalaTestArguments)).toMap
      )
    ) {

      override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): ModuleRun[Unit] => Option[String] = {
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

  final case class EvaluationWithJsonOutput(result: Either[TestCommandFailure, Unit], text: String) {

    lazy val json: JsonOutputRoot = JsonOutputRoot.read(text)
  }
}
