package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * The `TaskOutputCapture` of an evaluation of `scalatest/test`, over a real consolidation and a recording console. Also
 * holds the `NestedTaskLines` of the check and run evaluations, over an in-memory task graph.
 */
private[mill] final class TaskOutputWorld private (showsEachNestedTaskWriteOnTheConsole: Boolean) extends TaskOutputDriver with JvmTestModulesDriver {

  import InMemoryTask.*
  import TaskOutputWorld.*

  def this() = this(showsEachNestedTaskWriteOnTheConsole = false)

  val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

  val capture: TaskOutputCapture = new TaskOutputCapture(console)

  if (showsEachNestedTaskWriteOnTheConsole) {
    capture.testCommandStoppedBeforeTheConsolidationStarted()
  }

  private val tasks: InMemoryTaskGraph = new InMemoryTaskGraph

  private val runTaskLinesKeys = mutable.Map.empty[InMemoryTask, PromptKey]
  private var selection: Vector[ModuleName] = Vector.empty
  private var nestedEvaluations: Option[NestedEvaluations] = None
  private var consolidation: Option[ConsolidationUnderTest] = None
  private var consolidationEnded: Boolean = false

  def checkTaskLines: NestedTaskLines = startedNestedEvaluations.check

  def runTaskLines: NestedTaskLines = startedNestedEvaluations.run

  override def millsConsoleLines: Seq[String] = console.lines

  def addModuleDependency(dependents: Seq[String], dependency: String): Unit = {
    if (nestedEvaluations.isDefined) {
      throw new IllegalStateException("a module dependency must be added before scalatest/test runs")
    }
    tasks.addModuleDependency(dependents.map(ModuleName(_)), ModuleName(dependency))
  }

  /** In the run evaluation, Mill prefixes each line that compiling `module` writes with `prefix`, such as `12] `. The prefix without `] ` is the compile's prompt key. */
  def millPrefixesEachLineThatCompilingWrites(module: String, prefix: String): Unit =
    runTaskLinesKeys.update(Compile(ModuleName(module)), PromptKey(prefix.stripSuffix("] ").split('-').toSeq))

  /** Compiling `module` writes `lines` to stderr in one write, in the run evaluation. */
  override def compilingWrites(module: String, lines: Seq[String]): Unit = taskOfTheRunEvaluationWrites(Compile(ModuleName(module)), lines)

  def compilingLogsTheWarningInYellow(module: String, tag: String, message: String): Unit = compilingWrites(module, Seq(s"[$yellow$tag$reset] $message"))

  /** Compiling `module` fails, and Mill writes its line reporting that the compile failed. */
  def compilingFails(module: String): Unit = {
    val compile = Compile(ModuleName(module))
    taskOfTheRunEvaluationWrites(compile, Seq(taskFailedLineOf(compile.label)))
  }

  def millsTestRunnerWritesOutsideAnyRun(module: String, line: String): Unit = taskOfTheRunEvaluationWrites(Run(ModuleName(module)), Seq(line))

  def startScalatestTestOn(modules: Seq[String]): Unit = {
    if (nestedEvaluations.isDefined) {
      throw new IllegalStateException("scalatest/test is already running")
    }
    val selected = modules.map(jvmTestModuleOfTheBuild).toVector
    selection = selected
    val taskNodes = tasks.taskNodesOf(selected)
    nestedEvaluations = Some(
      NestedEvaluations(
        check = new NestedTaskLines(taskNodes, lineText, capture),
        run = new NestedTaskLines(taskNodes.withRunTasks(tasks.runTasksOf(selected)), lineText, capture)
      )
    )
  }

  def startConsolidation(): Unit = {
    val started = new ConsolidationUnderTest(moduleSelectors = SelectedModulesConsolidation.moduleSelectorsOf(selection))
    consolidation = Some(started)
    capture.consolidationStarted(started.consolidation)
  }

  override def openConsolidationOn(module: String): Unit = {
    startScalatestTestOn(Seq(module))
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
    TaskOutputWorld.nestedTaskWritesInOneWriteTo(capture, node, lines, stream, key)

  def scalatestTestWrites(text: String): Unit = TaskOutputWorld.testCommandWritesTo(capture, text)

  def endScalatestTest(): JsonOutputRoot = {
    if (consolidation.isEmpty) {
      startConsolidation()
    }
    if (!consolidationEnded) {
      endConsolidation()
    }
    consolidatedOutput
  }

  def endScalatestTestAndReadLinesCapturedAgainst(module: String): Seq[String] =
    endScalatestTest().capturedLinesOf(ModuleName(module)).map(_.textWithoutLineEnding)

  def endScalatestTestAndReadStderrLinesCapturedAgainst(module: String): Seq[String] =
    endScalatestTest().capturedLinesOf(ModuleName(module)).collect { case line: CapturedLine.Stderr => line.textWithoutLineEnding }

  def endScalatestTestAndReadLinesCapturedAgainstTheRoot(): Seq[String] = endScalatestTest().capturedLines.map(_.textWithoutLineEnding)

  def consolidatedOutput: JsonOutputRoot = startedConsolidation.jsonOutput

  private def startedConsolidation: ConsolidationUnderTest = consolidation.getOrElse(throw new IllegalStateException("the consolidation has not started"))

  private def startedNestedEvaluations: NestedEvaluations = nestedEvaluations.getOrElse(throw new IllegalStateException("scalatest/test is not running"))

  private def taskOfTheRunEvaluationWrites(task: InMemoryTask, lines: Seq[String]): Unit = {
    val key = runTaskLinesKeys.getOrElseUpdate(task, PromptKey(Seq("1", (runTaskLinesKeys.size + 1).toString)))
    TaskOutputWorld.taskWrites(runTaskLines, key, task, lines)
  }
}

private[mill] object TaskOutputWorld {

  private final case class NestedEvaluations(check: NestedTaskLines, run: NestedTaskLines)

  /**
   * A world whose capture passes each write it is given straight to the recording console, so the console records each
   * write that the nested evaluations' `NestedTaskLines` pass on.
   */
  def showingEachNestedTaskWriteOnTheConsole(): TaskOutputWorld = new TaskOutputWorld(showsEachNestedTaskWriteOnTheConsole = true)

  val taskKey: PromptKey = PromptKey(Seq("1", "1"))

  val lineText: TaskLineText = new TaskLineText(StandardCharsets.UTF_8)

  val yellow: String = "\u001b[33m"

  val reset: String = "\u001b[0m"

  /** Mill's uncoloured line reporting that the task with `label` failed. */
  def taskFailedLineOf(label: TaskLabel): String = s"[error] ${ label.value } task failed"

  /** The write of `lines` as a task makes it, each line with its line ending. */
  def taskWriteOf(lines: Seq[String], stream: LineStream): TaskWrite =
    TaskWrite(ArraySeq.unsafeWrapArray(lines.map(line => s"$line\n").mkString.getBytes(StandardCharsets.UTF_8)), stream)

  def capturedLinesOf(lines: Seq[String], stream: LineStream): Seq[CapturedLine] = lines.map(line => stream.capturedLineOf(s"$line\n"))

  def nestedTaskWritesInOneWriteTo(capture: TaskOutputCapture, node: OutputNode, lines: Seq[String], stream: LineStream = LineStream.Stdout, key: PromptKey = taskKey): Unit =
    capture.nestedTaskWrote(key, node, capturedLinesOf(lines, stream), taskWriteOf(lines, stream))

  def testCommandWritesTo(capture: TaskOutputCapture, text: String): Unit =
    capture.testCommandWrote(capturedLinesOf(Seq(text), LineStream.Stdout), taskWriteOf(Seq(text), LineStream.Stdout))

  def taskWrites(taskLines: NestedTaskLines, key: PromptKey, task: InMemoryTask, lines: Seq[String]): Unit = {
    taskLines.promptLineSet(key, task.label)
    taskLines.taskWrote(key, taskWriteOf(lines, LineStream.Stderr))
  }
}
