package org.scalatest.mill.output

import mill.api.{Logger, SystemStreams, SystemStreamsUtils}
import mill.scalatest.CapturingLogger
import org.scalatest.consolidation.{CapturedIO, Writer}
import org.scalatest.consolidation.testresults.state.{ConsolidatedTestResultState, ConsolidatedTestResultStateBuilder, ModuleResultState, RunOutput}
import org.scalatest.mill.modules.ModuleTasks
import org.scalatest.mill.output.lines.PlainTextDecoder
import org.scalatest.mill.output.tasks.TaskOutputNodes

import java.io.PrintStream
import java.nio.charset.Charset

private[mill] final class OutputCapture(log: Logger, charset: Charset, env: Map[String, String]) {

  private var progress: mill.scalatest.proto.ProgressRoute = null

  private val decoder = new PlainTextDecoder(charset)

  /**
   * Capture the output of calls to `System.out`, `System.err`, `Console` and `os.Inherit` in the code run
   * in `body`, writing it to `consolidation`. Once `body` has ended, drop whatever is still written to the
   * capture, such as by a process that a task left running in the background.
   *
   * Pass `body` a function that gives the logger that captures its tasks' output.
   */
  def root[A](consolidation: ConsolidatedTestResultStateBuilder)(body: (ModuleTasks => Logger) => A): A = {
    val console = SystemStreams.current.value
    val period = new CapturePeriod
    progress = new mill.scalatest.proto.ProgressRoute(log, console.out, env)
    mill.scalatest.proto.Current.route = progress
    val stdout = new CapturingStream(CapturedIO.Stdout(_), decoder, consolidation, period)
    val stderr = new CapturingStream(CapturedIO.Stderr(_), decoder, consolidation, period)
    try {
      // `System.setOut` would capture every thread in Mill's JVM.
      SystemStreamsUtils.withStreams(new SystemStreams(printStream(stdout), printStream(stderr), console.in)) {
        progress.around(body { tasks =>
          new CapturingLogger(progress.wrap(log), TaskOutputNodes.from(consolidation, tasks, _.inputs), decoder, period)
        })
      }
    } finally {
      period.end {
        stdout.flushLastLine()
        stderr.flushLastLine()
      }
    }
  }

  /** Write the lines captured against each module and its runs, then those captured against the root, to Mill's console. */
  def writeToConsole(consolidation: ConsolidatedTestResultState): Unit =
    (consolidation.modules.flatMap(capturedLinesOf) ++ consolidation.attachments.output).foreach {
      case CapturedIO.Stdout(line) => log.streams.out.println(line.stripLineEnd)
      case CapturedIO.Stderr(line) => log.streams.err.println(line.stripLineEnd)
    }

  private def capturedLinesOf(module: ModuleResultState): Seq[CapturedIO] =
    module.attachments.output ++ module.runs.flatMap(_.output).collect { case RunOutput.Captured(line) => line }

  /** The writer to Mill's console, which bypasses the capture. */
  val stdout: Writer = new StreamWriter(log.streams.out)

  private def printStream(stream: CapturingStream): PrintStream = new PrintStream(stream, false, charset)
}

private final class StreamWriter(stream: PrintStream) extends Writer {
  override def print(flush: Boolean)(s: String): Unit = {
    stream.print(s)
    if (flush) stream.flush()
  }

  override def println(line: String): Unit = stream.println(line)

  override def flush(): Unit = stream.flush()
}
