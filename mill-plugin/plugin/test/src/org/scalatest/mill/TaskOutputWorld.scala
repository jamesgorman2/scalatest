package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * A test command's `TaskOutputCapture`, over a real consolidation and a recording console, and the `NestedTaskLines`
 * of its two nested evaluations, over an in-memory task graph.
 */
private[mill] final class TaskOutputWorld {

  import TaskOutputWorld.*

  val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

  val capture: TaskOutputCapture = new TaskOutputCapture(console)

  val tasks: InMemoryTaskGraph = new InMemoryTaskGraph

  private val modulesOfTheBuild = mutable.LinkedHashSet.empty[ModuleName]
  private val runTaskLinesKeys = mutable.Map.empty[TaskLabel, PromptKey]
  private var selection: Vector[ModuleName] = Vector.empty
  private var consolidation: Option[ConsolidationUnderTest] = None
  private var consolidationEnded: Boolean = false

  private lazy val taskNodes: TaskNodes[TaskLabel] = tasks.taskNodesOf(selection)

  /** The check's task lines. Use it only after `runTestCommandOn` and every module dependency. */
  lazy val checkTaskLines: NestedTaskLines = new NestedTaskLines(taskNodes, lineText, capture)

  /** The run evaluation's task lines. Use it only after `runTestCommandOn` and every module dependency. */
  lazy val runTaskLines: NestedTaskLines = new NestedTaskLines(taskNodes.withRunTasks(tasks.runTasksOf(selection)), lineText, capture)

  def addJvmTestModules(modules: Seq[String]): Unit = modulesOfTheBuild ++= modules.map(ModuleName(_))

  /** Mill shows the lines of the run evaluation's task labelled `label` after `prefix`, such as `12] `, which is its key. */
  def millPrefixesTheLinesOf(label: TaskLabel, prefix: String): Unit =
    runTaskLinesKeys.update(label, PromptKey(prefix.stripSuffix("] ").split('-').toSeq))

  /** The task labelled `label` writes `taskWrite` in the run evaluation, under the key whose prompt line shows that label. */
  def taskOfTheRunWrites(label: TaskLabel, taskWrite: TaskWrite): Unit = {
    val key = runTaskLinesKeys.getOrElseUpdate(label, PromptKey(Seq("1", (runTaskLinesKeys.size + 1).toString)))
    runTaskLines.promptLineSet(key, label)
    runTaskLines.taskWrote(key, taskWrite)
  }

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
    nestedTaskWritesInOneWrite(node, Seq(text), stream, key)

  def nestedTaskWritesInOneWrite(node: OutputNode, lines: Seq[String], stream: LineStream = LineStream.Stdout, key: PromptKey = TaskOutputWorld.taskKey): Unit =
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

  def endTestCommandAndReadStderrLinesCapturedAgainst(module: String): Seq[String] =
    endTestCommand().capturedLinesOf(ModuleName(module)).collect { case line: CapturedLine.Stderr => TaskOutputWorld.textOf(line) }

  def endTestCommandAndReadLinesCapturedAgainstTheRoot(): Seq[String] = endTestCommand().capturedLines.map(TaskOutputWorld.textOf)

  def consolidatedOutput: JsonOutputRoot = startedConsolidation.jsonOutput

  private def startedConsolidation: ConsolidationUnderTest = consolidation.getOrElse(throw new IllegalStateException("the consolidation has not started"))
}

private[mill] object TaskOutputWorld {

  val taskKey: PromptKey = PromptKey(Seq("1", "1"))

  val lineText: TaskLineText = new TaskLineText(StandardCharsets.UTF_8)

  val yellow: String = "\u001b[33m"

  val reset: String = "\u001b[0m"

  /** The write of `lines` as a task makes it, each line with its line terminator. */
  def taskWriteOf(lines: Seq[String], stream: LineStream): TaskWrite =
    TaskWrite(ArraySeq.unsafeWrapArray(lines.map(line => s"$line\n").mkString.getBytes(StandardCharsets.UTF_8)), stream)

  /** The text of the captured line, without its line terminator. */
  def textOf(line: CapturedLine): String =
    line match {
      case CapturedLine.Stdout(text) => text.stripLineEnd
      case CapturedLine.Stderr(text) => text.stripLineEnd
    }

  def capturedLinesOf(lines: Seq[String], stream: LineStream): Seq[CapturedLine] = lines.map(line => stream.capturedLineOf(s"$line\n"))
}
