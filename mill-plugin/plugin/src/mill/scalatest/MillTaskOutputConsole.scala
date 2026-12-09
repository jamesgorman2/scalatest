package mill.scalatest

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import mill.api.Logger
import mill.api.SystemStreams
import org.scalatest.mill.LineStream
import org.scalatest.mill.TaskOutputConsole
import org.scalatest.mill.TaskWrite
import org.scalatest.mill.WriteOrigin

/**
 * Mill's console, for the writes that an evaluation of `scalatest/test` does not capture. A nested task's write goes to
 * Mill's prompt under the task's own key, so Mill shows it with that task's prefix. A write of the evaluation's own
 * streams goes, byte for byte, to the stream that `SystemStreams.current` held before the evaluation replaced it.
 *
 * Not API: in this package only to reach Mill's `private[mill]` prompt.
 */
final class MillTaskOutputConsole(log: Logger, originalStreams: SystemStreams) extends TaskOutputConsole {

  def write(origin: WriteOrigin, taskWrite: TaskWrite): Unit =
    origin match {
      case WriteOrigin.NestedTask(key) => log.prompt.logPrefixedLine(key.parts, bytesOf(taskWrite), taskWrite.stream == LineStream.Stdout)
      case WriteOrigin.TestCommandStreams => writeToOriginalStream(taskWrite)
    }

  private def bytesOf(taskWrite: TaskWrite): ByteArrayOutputStream = {
    val bytes = new ByteArrayOutputStream(taskWrite.bytes.length)
    bytes.write(taskWrite.bytes.toArray)
    bytes
  }

  private def writeToOriginalStream(taskWrite: TaskWrite): Unit = {
    val stream = originalStream(taskWrite.stream)
    stream.write(taskWrite.bytes.toArray)
    stream.flush()
  }

  private def originalStream(lineStream: LineStream): PrintStream =
    lineStream match {
      case LineStream.Stdout => originalStreams.out
      case LineStream.Stderr => originalStreams.err
    }
}
