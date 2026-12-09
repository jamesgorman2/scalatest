package org.scalatest.mill

import java.nio.charset.StandardCharsets
import mill.scalatest.CapturingLogger
import mill.scalatest.MillTaskOutputConsole
import mill.scalatest.NestedTaskLogger
import mill.scalatest.RecordingPrompt
import mill.scalatest.TestCommandLog
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.ModuleName

private[mill] final class NestedEvaluationWorld extends JvmTestModulesDriver {

  import NestedEvaluationWorld.*

  private var evaluation: Option[EvaluationOfScalatestTest] = None

  def startScalatestTestOn(module: String, debugOutput: Boolean): Unit = {
    val testModule = jvmTestModuleOfTheBuild(module)
    require(evaluation.isEmpty, "scalatest/test is already running")
    evaluation = Some(new EvaluationOfScalatestTest(testModule, debugOutput))
  }

  def compilingWritesTheDebugLine(module: String, line: String): Unit = startedEvaluation.compileOf(ModuleName(module)).debug(line)

  def endScalatestTestAndReadLinesCapturedAgainst(module: String): Seq[String] = startedEvaluation.endConsolidationAndReadLinesCapturedAgainst(module)

  private def startedEvaluation: EvaluationOfScalatestTest = evaluation.getOrElse(throw new IllegalStateException("scalatest/test is not running"))
}

private object NestedEvaluationWorld {

  private val compileKey: PromptKey = PromptKey(Seq("12"))

  private final class EvaluationOfScalatestTest(selected: ModuleName, debugOutput: Boolean) {

    private val testCommandLog = new TestCommandLog(new RecordingPrompt(debugOutput))

    private val capture = new TaskOutputCapture(new MillTaskOutputConsole(testCommandLog, DiscardingSystemStreams()))

    private val taskNodes = new TaskNodes[TaskLabel](Map(selected -> Seq(compileLabelOf(selected))), _ => Nil, identity)

    private val evaluationLogger = new CapturingLogger(testCommandLog, new NestedTaskLines(taskNodes, new TaskLineText(StandardCharsets.UTF_8), capture))

    private val consolidation = SelectedModulesConsolidation.start(Seq(selected))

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
