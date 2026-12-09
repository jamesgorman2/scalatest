package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/**
 * An evaluation of `scalatest/test` over a build whose check writes through the check evaluation's `NestedTaskLines`, with a
 * real `TaskOutputCapture` over a recording console.
 */
private[mill] final class CheckOutputWorld extends MillsConsoleDriver with JvmTestModulesDriver {

  private val console = new RecordingTaskOutputConsole

  private val capture = new TaskOutputCapture(console)

  private val tasks = new InMemoryTaskGraph

  private val outputTargets = new RecordingOutputTargets

  private var selection: Vector[ModuleName] = Vector.empty

  private var checkWrites: Vector[(ModuleName, String)] = Vector.empty

  override def millsConsoleLines: Seq[String] = console.lines

  def selectTestModules(modules: Seq[String]): Unit = selection = modules.map(jvmTestModuleOfTheBuild).toVector

  def addCheckWrite(module: String, line: String): Unit = checkWrites :+= ModuleName(module) -> line

  def evaluateScalatestTestWhoseCheckWrites(module: String, line: String): Unit = {
    addCheckWrite(module, line)
    execute(buildOfTheModules)
  }

  /** The check finds that the selected modules cannot run. */
  def evaluateScalatestTestThatStopsBeforeTheConsolidationStarts(): Unit =
    execute(new RecordingTestCommandBuild(selectedJvmModules, checks = selection.map(_ -> CheckOutputWorld.checkWithoutThisRelease).toMap))

  def linesCapturedAgainst(module: String): Seq[String] =
    JsonOutputRoot.read(outputTargets.written(TestCommandUnderTest.workspaceRoot.resolve(CheckOutputWorld.report))).capturedLinesOf(ModuleName(module)).map(_.textWithoutLineEnding)

  private def buildOfTheModules: RecordingTestCommandBuild = new RecordingTestCommandBuild(selectedJvmModules)

  private def selectedJvmModules: Seq[SelectedModule[Unit]] = selection.map(module => RecordingTestCommandBuild.jvmModule(module.value))

  private def execute(build: RecordingTestCommandBuild): Unit = {
    val checkLines = new NestedTaskLines(tasks.taskNodesOf(selection), TaskOutputWorld.lineText, capture)
    val testCommand = new TestCommandUnderTest(build.withCheckFirstDoing(writeTheChecksLines(checkLines)), outputTargets.at, newCapture = () => capture)
    testCommand.execute(selection.map(_.value) ++ Seq("-fJ", CheckOutputWorld.report)*)
  }

  private def writeTheChecksLines(checkLines: NestedTaskLines): Unit =
    checkWrites.zipWithIndex.foreach { case ((module, line), index) =>
      TaskOutputWorld.taskWrites(checkLines, PromptKey(Seq("1", (index + 1).toString)), InMemoryTask.Check(module), Seq(line))
    }
}

private object CheckOutputWorld {

  private val report: String = "report.json"

  private val checkWithoutThisRelease: ModuleCheck = ModuleCheck(Nil, Set.empty)
}
