package org.scalatest.mill.eventlog

import java.io.FileInputStream
import java.util

private[mill] trait EventLogFile {

  def name: String

  def exists: Boolean

  def open(): EventLogInput
}

private[mill] trait EventLogInput {

  /** Read the bytes available now, or none at the end of the file. */
  def readAvailable(): Array[Byte]

  def close(): Unit
}

private[mill] object EventLogFile {

  def apply(path: os.Path): EventLogFile = Impl(path)

  private final class Impl(path: os.Path) extends EventLogFile {

    def name: String = path.toString

    def exists: Boolean = os.exists(path)

    def open(): EventLogInput = new Input(new FileInputStream(path.toIO))
  }

  private final class Input(stream: FileInputStream) extends EventLogInput {

    private val buffer = new Array[Byte](64 * 1024)

    def readAvailable(): Array[Byte] = util.Arrays.copyOf(buffer, Math.max(stream.read(buffer), 0))

    def close(): Unit = stream.close()
  }
}
