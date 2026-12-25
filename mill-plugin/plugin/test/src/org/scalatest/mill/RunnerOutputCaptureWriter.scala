package org.scalatest.mill

import java.io.PrintStream
import java.nio.charset.StandardCharsets
import org.scalatest.mill.output.RunnerOutputCapture

private[mill] object RunnerOutputCaptureWriter {

  def writeStdout(capture: RunnerOutputCapture, text: String): Unit = write(capture.stdout, text)

  def writeStderr(capture: RunnerOutputCapture, text: String): Unit = write(capture.stderr, text)

  private def write(stream: PrintStream, text: String): Unit = {
    val bytes = text.getBytes(StandardCharsets.UTF_8)
    stream.write(bytes, 0, bytes.length)
  }
}
