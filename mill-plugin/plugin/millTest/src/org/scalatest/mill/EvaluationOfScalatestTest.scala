package org.scalatest.mill

import java.nio.charset.StandardCharsets
import mill.api.Logger
import mill.api.SystemStreamsUtils
import mill.scalatest.CapturingLogger
import mill.scalatest.NestedTaskLogger
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.mill.output.CapturePeriod
import org.scalatest.mill.output.OutputCapture
import org.scalatest.mill.output.lines.PlainTextDecoder
import org.scalatest.mill.output.tasks.TaskLabel
import org.scalatest.mill.output.tasks.TaskOutputNodes
import scala.collection.mutable
import scala.util.Using

/**
 * An evaluation of `scalatest/test`, with the check and the run it nests. It holds each write that a test gives it, then
 * makes them all, in the order given, when the test first reads its output.
 *
 * The nested tasks are in memory, so this builds their capturing loggers itself: `OutputCapture` builds one only over
 * Mill's own tasks.
 */
private[mill] final class EvaluationOfScalatestTest(selected: Seq[ModuleName], tasks: InMemoryTaskGraph, debugOutput: Boolean) {

  private val console = new MillsConsole(debugOutput = debugOutput)

  private val consolidation = SelectedModulesConsolidation.start(selected)

  private val checkLogger = loggerCapturing(tasks.tasksOfTheCheckOf(selected))

  private val runLogger = loggerCapturing(tasks.tasksOfTheRunOf(selected))

  private val writesWhileTheConsolidationIsOpen = mutable.ArrayBuffer.empty[() => Unit]

  private val writesAfterTheConsolidationEnds = mutable.ArrayBuffer.empty[() => Unit]

  private var laterWrites = writesWhileTheConsolidationIsOpen

  def endConsolidation(): Unit = laterWrites = writesAfterTheConsolidationEnds

  def taskOfTheCheckWrites(task: InMemoryTask, key: Seq[String])(write: NestedTaskLogger => Unit): Unit = nestedTaskWrites(checkLogger, task, key)(write)

  def taskOfTheRunWrites(task: InMemoryTask, key: Seq[String])(write: NestedTaskLogger => Unit): Unit = nestedTaskWrites(runLogger, task, key)(write)

  def ownTaskWrites(line: String): Unit = add(println(line))

  def compileOnTheSameCommandLineWrites(compile: CompileOnTheSameCommandLine, lines: Seq[String]): Unit = add(compile.writes(lines, console.streams))

  def linesCapturedAgainst(module: ModuleName): Seq[CapturedIO] = consolidated.modules.filter(_.name == module).flatMap(_.attachments.output)

  def linesCapturedAgainstTheRoot: Seq[CapturedIO] = consolidated.attachments.output

  def millsConsoleLines: Seq[String] = {
    consolidated
    console.lines
  }

  // Mill replaces `System.out` and `System.err` for its whole JVM with proxies to each thread's `SystemStreams.current`,
  // so a capture that replaced `System.out` would also capture other tasks on the same command line.
  private lazy val consolidated: ConsolidatedTestResultState =
    Using.resource(console) { _ =>
      SystemStreamsUtils.withTopLevelSystemStreamProxy {
        SystemStreamsUtils.withStreams(console.streams) {
          new OutputCapture(console.log, StandardCharsets.UTF_8).root(consolidation)(_ => writesWhileTheConsolidationIsOpen.foreach(_()))
          consolidation.end()
          writesAfterTheConsolidationEnds.foreach(_())
          consolidation.state
        }
      }
    }

  private def add(write: => Unit): Unit = laterWrites += (() => write)

  private def nestedTaskWrites(evaluationLogger: Logger, task: InMemoryTask, key: Seq[String])(write: NestedTaskLogger => Unit): Unit =
    add(write(new NestedTaskLogger(evaluationLogger, key, TaskLabel(task.toString))))

  private def loggerCapturing(ownTasks: Map[ModuleName, Seq[InMemoryTask]]): Logger =
    new CapturingLogger(console.log, TaskOutputNodes.from(consolidation, ownTasks, tasks.inputsOf), new PlainTextDecoder(StandardCharsets.UTF_8), new CapturePeriod)
}
