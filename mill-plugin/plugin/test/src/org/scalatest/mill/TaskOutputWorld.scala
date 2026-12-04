package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** A test command's `TaskOutputCapture`, over a real consolidation and a recording console. */
private[mill] final class TaskOutputWorld {

  val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

  val capture: TaskOutputCapture = new TaskOutputCapture(console)

  private val modulesOfTheBuild = mutable.LinkedHashSet.empty[ModuleName]
  private var selection: Vector[ModuleName] = Vector.empty
  private var consolidation: Option[ConsolidationUnderTest] = None
  private var consolidationEnded: Boolean = false

  def addJvmTestModules(modules: Seq[String]): Unit = modulesOfTheBuild ++= modules.map(ModuleName(_))

  def runTestCommandOn(modules: Seq[String]): Unit = {
    val selected = modules.map(ModuleName(_)).toVector
    require(selected.forall(modulesOfTheBuild.contains), s"the build has no module ${ selected.filterNot(modulesOfTheBuild.contains).map(_.value).mkString(", ") }")
    selection = selected
  }

  def startConsolidation(): Unit = {
    val started = new ConsolidationUnderTest(moduleSelectors = selection.map(module => ModuleSelector(module.value, Vector(module))))
    consolidation = Some(started)
    capture.consolidationStarted(started.consolidation)
  }

  def openConsolidationOn(module: String): Unit = {
    runTestCommandOn(Seq(module))
    startConsolidation()
  }

  def endConsolidationOn(module: String): Unit = {
    openConsolidationOn(module)
    endConsolidation()
  }

  def endConsolidation(whileEnding: => Unit = ()): Unit = {
    capture.endConsolidation {
      whileEnding
      startedConsolidation.end()
    }
    consolidationEnded = true
  }

  def stopBeforeTheConsolidationStarts(): Unit = capture.testCommandStoppedBeforeTheConsolidationStarted()

  def nestedTaskWrites(node: OutputNode, text: String, stream: LineStream = LineStream.Stdout, key: PromptKey = TaskOutputWorld.taskKey): Unit =
    nestedTaskWritesTheLines(node, Seq(text), stream, key)

  /** A nested task writes `lines` in one write. */
  def nestedTaskWritesTheLines(node: OutputNode, lines: Seq[String], stream: LineStream = LineStream.Stdout, key: PromptKey = TaskOutputWorld.taskKey): Unit =
    capture.nestedTaskWrote(key, node, TaskOutputWorld.capturedLinesOf(lines, stream), TaskOutputWorld.taskWriteOf(lines, stream))

  def nestedTaskOfModuleWrites(module: String, text: String): Unit = nestedTaskWrites(OutputNode.Module(ModuleName(module)), text)

  def testCommandWrites(text: String, stream: LineStream = LineStream.Stdout): Unit =
    capture.testCommandWrote(TaskOutputWorld.capturedLinesOf(Seq(text), stream), TaskOutputWorld.taskWriteOf(Seq(text), stream))

  def endTestCommand(): JsonOutputRoot = {
    if (consolidation.isEmpty) {
      startConsolidation()
    }
    if (!consolidationEnded) {
      endConsolidation()
    }
    consolidatedOutput
  }

  def endTestCommandAndReadLinesCapturedAgainst(module: String): Seq[String] = endTestCommand().capturedLinesOf(ModuleName(module)).map(TaskOutputWorld.textOf)

  def consolidatedOutput: JsonOutputRoot = startedConsolidation.jsonOutput

  private def startedConsolidation: ConsolidationUnderTest = consolidation.getOrElse(throw new IllegalStateException("the consolidation has not started"))
}

private[mill] object TaskOutputWorld {

  val taskKey: PromptKey = PromptKey(Seq("1", "1"))

  /** The write of `lines` as a task makes it, each line with its line terminator. */
  def taskWriteOf(lines: Seq[String], stream: LineStream): TaskWrite =
    TaskWrite(ArraySeq.unsafeWrapArray(lines.map(line => s"$line\n").mkString.getBytes(StandardCharsets.UTF_8)), stream)

  /** The text of the captured line, without its line terminator. */
  def textOf(line: CapturedLine): String =
    line match {
      case CapturedLine.Stdout(text) => text.stripLineEnd
      case CapturedLine.Stderr(text) => text.stripLineEnd
    }

  def capturedLinesOf(lines: Seq[String], stream: LineStream): Seq[CapturedLine] = lines.map(capturedLineOf(_, stream))

  private def capturedLineOf(text: String, stream: LineStream): CapturedLine =
    stream match {
      case LineStream.Stdout => CapturedLine.Stdout(s"$text\n")
      case LineStream.Stderr => CapturedLine.Stderr(s"$text\n")
    }
}
