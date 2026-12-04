package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/**
 * A run of the test command over a build whose check writes through the check evaluation's `NestedTaskLines`, with a
 * real `TaskOutputCapture` over a recording console.
 */
private[mill] final class CheckOutputWorld extends MillsConsoleDriver {

  private val console = new RecordingTaskOutputConsole

  private val capture = new TaskOutputCapture(console)

  private val tasks = new InMemoryTaskGraph

  private val outputTargets = new RecordingOutputTargets

  private val modulesOfTheBuild = mutable.LinkedHashSet.empty[ModuleName]

  private var selection: Vector[ModuleName] = Vector.empty

  private var checkWrites: Vector[(ModuleName, String)] = Vector.empty

  override def millsConsoleLines: Seq[String] = console.lines

  def addJvmTestModules(modules: Seq[String]): Unit = modulesOfTheBuild ++= modules.map(ModuleName(_))

  def runTestCommandOn(modules: Seq[String]): Unit = {
    val selected = modules.map(ModuleName(_)).toVector
    require(selected.forall(modulesOfTheBuild.contains), s"the build has no module ${ selected.filterNot(modulesOfTheBuild.contains).map(_.value).mkString(", ") }")
    selection = selected
  }

  def checkingWrote(module: String, line: String): Unit = checkWrites :+= ModuleName(module) -> line

  /** Runs the test command, whose check of `module` writes `line`, to its end. */
  def checkingWrites(module: String, line: String): Unit = {
    checkingWrote(module, line)
    execute(buildOfTheModules)
  }

  /** Runs the test command, which stops before the consolidation starts, as the check finds that no selected module can run. */
  def stopBeforeTheConsolidationStarts(): Unit =
    execute(new RecordingTestCommandBuild(selectedJvmModules, checks = selection.map(_ -> CheckOutputWorld.checkWithoutThisRelease).toMap))

  def linesCapturedAgainst(module: String): Seq[String] =
    JsonOutputRoot.read(outputTargets.written(TestCommandUnderTest.workspaceRoot.resolve(CheckOutputWorld.report))).capturedLinesOf(ModuleName(module)).map(TaskLineText.textWithoutLineEnding)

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
