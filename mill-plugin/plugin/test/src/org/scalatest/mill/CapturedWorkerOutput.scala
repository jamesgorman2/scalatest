package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.RunnerOutputCaptureWriter.writeStderr
import org.scalatest.mill.RunnerOutputCaptureWriter.writeStdout
import org.scalatest.mill.output.RunnerOutputCapture

/**
 * The human-readable output, in colour, of core.test's one run of the suite, whose worker's stdout and stderr
 * `scalatest/test` captures as the worker writes them.
 */
private[mill] final class CapturedWorkerOutput(suite: SucceedingSuite) {

  def ofWorkerWritingToStdout(lines: String*): Seq[String] = humanReadableOutput(capture => lines.foreach(line => writeStdout(capture, s"$line\n")))

  /** The worker writes `out 1` to `out <count>` to stdout and `err 1` to `err <count>` to stderr, each from its own thread. */
  def ofWorkerWritingToBothStreamsAtOnce(count: Int): Seq[String] =
    humanReadableOutput { capture =>
      val start = new CountDownLatch(1)
      val writers = Seq(writingLines(writeStdout(capture, _), "out", count, start), writingLines(writeStderr(capture, _), "err", count, start))
      start.countDown()
      writers.foreach(_.join())
    }

  private def humanReadableOutput(worker: RunnerOutputCapture => Unit): Seq[String] = {
    val consolidationUnderTest = new ConsolidationUnderTest
    val capture = new RunnerOutputCapture(StandardCharsets.UTF_8)
    val run = consolidationUnderTest.module(ModuleName("core.test")).addRun(None)
    capture.addTo(run)
    worker(capture)
    capture.flushAndStop()
    suite.addTo(run)
    run.end()
    consolidationUnderTest.end()
    consolidationUnderTest.colouredOutput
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
