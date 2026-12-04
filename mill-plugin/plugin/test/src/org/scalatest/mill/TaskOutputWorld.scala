package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * A test command's `TaskOutputCapture`, over a real consolidation and a recording console. Also holds the
 * `NestedTaskLines` of the check and run evaluations, over an in-memory task graph.
 */
private[mill] final class TaskOutputWorld extends TaskOutputDriver {

  import InMemoryTask.*
  import TaskOutputWorld.*

  val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

  val capture: TaskOutputCapture = new TaskOutputCapture(console)

  private val tasks: InMemoryTaskGraph = new InMemoryTaskGraph

  private val modulesOfTheBuild = mutable.LinkedHashSet.empty[ModuleName]
  private val runTaskLinesKeys = mutable.Map.empty[InMemoryTask, PromptKey]
  private var selection: Vector[ModuleName] = Vector.empty
  private var nestedEvaluations: Option[NestedEvaluations] = None
  private var consolidation: Option[ConsolidationUnderTest] = None
  private var consolidationEnded: Boolean = false

  def checkTaskLines: NestedTaskLines = startedNestedEvaluations.check

  def runTaskLines: NestedTaskLines = startedNestedEvaluations.run

  override def millsConsoleLines: Seq[String] = console.lines

  def addJvmTestModules(modules: Seq[String]): Unit = modulesOfTheBuild ++= modules.map(ModuleName(_))

  def addModuleDependency(dependents: Seq[String], dependency: String): Unit = {
    if (nestedEvaluations.isDefined) {
      throw new IllegalStateException("a module dependency must be added before the test command runs")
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

  def runTestCommandOn(modules: Seq[String]): Unit = {
    if (nestedEvaluations.isDefined) {
      throw new IllegalStateException("the test command is already running")
    }
    val selected = modules.map(ModuleName(_)).toVector
    require(selected.forall(modulesOfTheBuild.contains), s"the build has no module ${ selected.filterNot(modulesOfTheBuild.contains).map(_.value).mkString(", ") }")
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
    TaskOutputWorld.nestedTaskWritesInOneWriteTo(capture, node, lines, stream, key)

  def testCommandWrites(text: String): Unit = TaskOutputWorld.testCommandWritesTo(capture, text)

  def endTestCommand(): JsonOutputRoot = {
    if (consolidation.isEmpty) {
      startConsolidation()
    }
    if (!consolidationEnded) {
      endConsolidation()
    }
    consolidatedOutput
  }

  def endTestCommandAndReadLinesCapturedAgainst(module: String): Seq[String] =
    endTestCommand().capturedLinesOf(ModuleName(module)).map(TaskLineText.textWithoutLineEnding)

  def endTestCommandAndReadStderrLinesCapturedAgainst(module: String): Seq[String] =
    endTestCommand().capturedLinesOf(ModuleName(module)).collect { case line: CapturedLine.Stderr => TaskLineText.textWithoutLineEnding(line) }

  def endTestCommandAndReadLinesCapturedAgainstTheRoot(): Seq[String] = endTestCommand().capturedLines.map(TaskLineText.textWithoutLineEnding)

  def consolidatedOutput: JsonOutputRoot = startedConsolidation.jsonOutput

  private def startedConsolidation: ConsolidationUnderTest = consolidation.getOrElse(throw new IllegalStateException("the consolidation has not started"))

  private def startedNestedEvaluations: NestedEvaluations = nestedEvaluations.getOrElse(throw new IllegalStateException("the test command is not running"))

  private def taskOfTheRunEvaluationWrites(task: InMemoryTask, lines: Seq[String]): Unit = {
    val key = runTaskLinesKeys.getOrElseUpdate(task, PromptKey(Seq("1", (runTaskLinesKeys.size + 1).toString)))
    TaskOutputWorld.taskWrites(runTaskLines, key, task, lines)
  }
}

private[mill] object TaskOutputWorld {

  private final case class NestedEvaluations(check: NestedTaskLines, run: NestedTaskLines)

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

  /** The task writes `lines` to stderr in one write, under `key`, whose prompt line shows the task's label. */
  def taskWrites(taskLines: NestedTaskLines, key: PromptKey, task: InMemoryTask, lines: Seq[String]): Unit = {
    taskLines.promptLineSet(key, task.label)
    taskLines.taskWrote(key, taskWriteOf(lines, LineStream.Stderr))
  }

  /** A world whose capture shows each write on the console as it arrives, as after the test command stops before the consolidation starts. */
  def showingEveryWriteOnTheConsole(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    world.capture.testCommandStoppedBeforeTheConsolidationStarted()
    world
  }
}
