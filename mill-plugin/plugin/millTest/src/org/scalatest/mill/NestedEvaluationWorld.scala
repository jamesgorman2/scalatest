package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.time.Instant
import mill.scalatest.CapturingLogger
import mill.scalatest.MillTaskOutputConsole
import mill.scalatest.NestedTaskLogger
import mill.scalatest.RecordingPrompt
import mill.scalatest.TestCommandLog
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import scala.collection.mutable

/**
 * A test command whose nested evaluation's logger is a `CapturingLogger` over the test command's log. Each selected
 * module's compile is a task its tests depend on.
 */
private[mill] final class NestedEvaluationWorld {

  import NestedEvaluationWorld.*

  private val modulesOfTheBuild = mutable.LinkedHashSet.empty[ModuleName]

  private var testCommand: Option[RunningTestCommand] = None

  def addJvmTestModules(modules: Seq[String]): Unit = modulesOfTheBuild ++= modules.map(ModuleName(_))

  def runTestCommandOn(module: String, debugOutput: Boolean): Unit = {
    val testModule = ModuleName(module)
    require(modulesOfTheBuild.contains(testModule), s"the build has no module $module")
    require(testCommand.isEmpty, "the test command is already running")
    testCommand = Some(new RunningTestCommand(testModule, debugOutput))
  }

  def compilingWritesTheDebugLine(module: String, line: String): Unit = runningTestCommand.compileOf(ModuleName(module)).debug(line)

  def endTestCommandAndReadLinesCapturedAgainst(module: String): Seq[String] = runningTestCommand.endConsolidationAndReadLinesCapturedAgainst(module)

  private def runningTestCommand: RunningTestCommand = testCommand.getOrElse(throw new IllegalStateException("the test command is not running"))
}

private object NestedEvaluationWorld {

  private val compileKey: PromptKey = PromptKey(Seq("12"))

  private final class RunningTestCommand(selected: ModuleName, debugOutput: Boolean) {

    private val testCommandLog = new TestCommandLog(new RecordingPrompt(debugOutput))

    private val capture = new TaskOutputCapture(new MillTaskOutputConsole(testCommandLog, DiscardingSystemStreams()))

    private val taskNodes = new TaskNodes[TaskLabel](Map(selected -> Seq(compileLabelOf(selected))), _ => Nil, identity)

    private val evaluationLogger = new CapturingLogger(testCommandLog, new NestedTaskLines(taskNodes, new TaskLineText(StandardCharsets.UTF_8), capture))

    private val consolidation = Consolidation.start(Vector(ModuleSelector(selected.value, Vector(selected))), BuildTool("Mill", "1.3.1"), () => Instant.EPOCH)

    private lazy val consolidatedJson: ujson.Value = {
      capture.consolidationStarted(consolidation)
      val text = new StringBuilder
      capture.endConsolidation(consolidation.end()).write(Vector(JsonWriter(piece => text.append(piece))))
      ujson.read(text.toString)
    }

    def compileOf(module: ModuleName): NestedTaskLogger = new NestedTaskLogger(evaluationLogger, compileKey, compileLabelOf(module))

    def endConsolidationAndReadLinesCapturedAgainst(module: String): Seq[String] =
      consolidatedJson("contents").arr.toSeq
        .filter(node => node("name").str == module)
        .flatMap(node => node.obj.get("output").toSeq.flatMap(_.arr))
        .filter(item => item("kind").str == "stdio")
        .map(item => item("text").str.stripLineEnd)
  }

  private def compileLabelOf(module: ModuleName): TaskLabel = TaskLabel(s"${ module.value }.compile")
}
