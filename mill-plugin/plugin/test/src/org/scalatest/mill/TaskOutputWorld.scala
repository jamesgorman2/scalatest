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
 *
 * In that graph, a test module's goal tasks are its check task and the task that gives its tests their inputs, which
 * takes the module's compile as its input. A module's compile takes the compile of each module it depends on.
 */
private[mill] final class TaskOutputWorld {

  import TaskOutputWorld.*

  val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

  val capture: TaskOutputCapture = new TaskOutputCapture(console)

  private val modulesOfTheBuild = mutable.LinkedHashSet.empty[ModuleName]
  private val taskInputs = mutable.Map.empty[String, Vector[String]]
  private val runEvaluationKeys = mutable.Map.empty[String, PromptKey]
  private var selection: Vector[ModuleName] = Vector.empty
  private var consolidation: Option[ConsolidationUnderTest] = None
  private var consolidationEnded: Boolean = false

  /** The `TaskNodes` of the selected modules, built at its first use. */
  lazy val taskNodes: TaskNodes[String] =
    new TaskNodes(selection.map(module => module -> Seq(checkOf(module.value), testInputsOf(module.value))).toMap, inputsOf, identity)

  /** The check's `NestedTaskLines`, built at its first use. */
  lazy val checkEvaluation: NestedTaskLines = new NestedTaskLines(taskNodes, lineText, capture)

  /** The run evaluation's `NestedTaskLines`, built at its first use. */
  lazy val runEvaluation: NestedTaskLines =
    new NestedTaskLines(taskNodes.withRunTasks(selection.map(module => module -> runOf(module.value)).toMap), lineText, capture)

  def addJvmTestModules(modules: Seq[String]): Unit = modulesOfTheBuild ++= modules.map(ModuleName(_))

  def addModuleDependency(dependent: String, dependency: String): Unit =
    taskInputs.update(compileOf(dependent), taskInputs.getOrElse(compileOf(dependent), Vector.empty) :+ compileOf(dependency))

  /** The task labelled `label` writes `taskWrite` in the run evaluation, under the key whose prompt line shows that label. */
  def taskOfTheRunWrites(label: String, taskWrite: TaskWrite): Unit = {
    val key = runEvaluationKeys.getOrElseUpdate(label, PromptKey(Seq("1", (runEvaluationKeys.size + 1).toString)))
    runEvaluation.promptLineSet(key, label)
    runEvaluation.taskWrote(key, taskWrite)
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

  def consolidatedOutput: JsonOutputRoot = startedConsolidation.jsonOutput

  private def inputsOf(task: String): Seq[String] =
    task match {
      case TestInputsTask(module) => Seq(compileOf(module))
      case RunTask(module) => Seq(testInputsOf(module))
      case other => taskInputs.getOrElse(other, Vector.empty)
    }

  private def startedConsolidation: ConsolidationUnderTest = consolidation.getOrElse(throw new IllegalStateException("the consolidation has not started"))
}

private[mill] object TaskOutputWorld {

  val taskKey: PromptKey = PromptKey(Seq("1", "1"))

  val lineText: TaskLineText = new TaskLineText(StandardCharsets.UTF_8)

  private val TestInputsTask = "test inputs of (.+)".r

  private val RunTask = "run of (.+)".r

  def compileOf(module: String): String = s"$module.compile"

  def checkOf(module: String): String = s"check of $module"

  def testInputsOf(module: String): String = s"test inputs of $module"

  def runOf(module: String): String = s"run of $module"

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

  def capturedLinesOf(lines: Seq[String], stream: LineStream): Seq[CapturedLine] = lines.map(capturedLineOf(_, stream))

  private def capturedLineOf(text: String, stream: LineStream): CapturedLine =
    stream match {
      case LineStream.Stdout => CapturedLine.Stdout(s"$text\n")
      case LineStream.Stderr => CapturedLine.Stderr(s"$text\n")
    }
}
