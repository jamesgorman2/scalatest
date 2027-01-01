package org.scalatest.mill

import java.io.OutputStream
import java.nio.charset.StandardCharsets
import scala.concurrent.duration.DurationInt

/** What Mill has written to one stream of the user's console, one text for each write. */
private[mill] final class ConsoleRecording extends OutputStream {

  private var recorded: Vector[String] = Vector.empty

  def writes: Vector[String] = synchronized(recorded)

  override def write(byte: Int): Unit = write(Array(byte.toByte), 0, 1)

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit =
    synchronized {
      recorded :+= new String(bytes, offset, length, StandardCharsets.UTF_8)
      notifyAll()
    }

  def awaitText(condition: String => Boolean): Unit =
    synchronized {
      val deadline = 30.seconds.fromNow
      while (!condition(recorded.mkString)) {
        if (deadline.isOverdue()) throw new IllegalStateException(s"Mill's console did not receive the text in time: ${ recorded.mkString }")
        wait(deadline.timeLeft.toMillis.max(1))
      }
    }
}
