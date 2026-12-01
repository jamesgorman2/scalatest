package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import mill.api.daemon.internal.TestReporter.LogLevel
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.mill.OutputCaptureWriter.writeStderr
import org.scalatest.mill.OutputCaptureWriter.writeStdout
import scala.collection.mutable

/**
 * The human-readable output, in colour, of core.test's one run of the suite, whose worker's stdout and stderr the test
 * command captures as the worker writes them.
 */
private[mill] final class CapturedWorkerOutput(suite: SampleSuite) {

  def ofWorkerWritingToStdout(lines: String*): Seq[String] = humanReadableOutput(capture => lines.foreach(line => writeStdout(capture, s"$line\n")))

  /** The worker writes `out 1` to `out <count>` to stdout and `err 1` to `err <count>` to stderr, each from its own thread. */
  def ofWorkerWritingToBothStreamsAtOnce(count: Int): Seq[String] =
    humanReadableOutput { capture =>
      val start = new CountDownLatch(1)
      val writers = Seq(writingLines(writeStdout(capture, _), "out", count, start), writingLines(writeStderr(capture, _), "err", count, start))
      start.countDown()
      writers.foreach(_.join())
    }

  /** The worker runs at the level the test command gives it for the module's `testLogLevel`, then writes the lines to stdout. */
  def ofWorkerAtTestLogLevel(testLogLevel: LogLevel, stdoutLines: String*): Seq[String] =
    humanReadableOutput { capture =>
      // Below Info, Mill's test reporter writes the line to the worker's stderr before the test class runs.
      if (WorkerLogLevel.clamped(testLogLevel.level) < LogLevel.Info.level) {
        writeStderr(capture, s"Running Test Class ${suite.className.value}\n")
      }
      stdoutLines.foreach(line => writeStdout(capture, s"$line\n"))
    }

  private def humanReadableOutput(worker: OutputCapture => Unit): Seq[String] = {
    val consolidation = new ConsolidationUnderTest().consolidation
    val capture = new OutputCapture(StandardCharsets.UTF_8)
    consolidation.addRun(ModuleName("core.test")) { feed =>
      capture.addTo(feed.add)
      worker(capture)
      capture.endStreams()
      SampleSuite.run(Seq(suite)).foreach(line => feed.add(RunEvent.decode(line)))
    }
    consolidation.end()
    val lines = mutable.Buffer.empty[String]
    consolidation.write(Vector(HumanReadableWriter(line => lines += line)))
    lines.toSeq
  }

  private def writingLines(write: String => Unit, prefix: String, count: Int, start: CountDownLatch): Thread = {
    val thread = new Thread(() => {
      start.await()
      (1 to count).foreach { index =>
        // A pump thread hands on whatever bytes it has read, which can end part-way through a line.
        val line = s"$prefix $index\n"
        write(line.take(3))
        write(line.drop(3))
      }
    })
    thread.start()
    thread
  }
}

private[mill] object CapturedWorkerOutput {

  def underRunOne(lines: Seq[String]): Seq[String] = {
    val run = lines.indexWhere(line => HumanReadableLines.withoutColourOrIndent(Seq(line)) == Seq("Run 1:"))
    lines.drop(run + 1).takeWhile(line => indentOf(line) > indentOf(lines(run)))
  }

  private def indentOf(line: String): Int = line.takeWhile(_ == ' ').length
}
