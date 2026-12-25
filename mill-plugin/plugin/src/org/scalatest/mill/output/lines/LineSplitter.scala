package org.scalatest.mill.output.lines

import java.io.ByteArrayOutputStream

/** Split bytes into lines at each `\n`, keeping each line's ending. Not thread-safe. */
private[mill] final class LineSplitter(line: Array[Byte] => Unit) {

  private val buffer = new ByteArrayOutputStream()

  def append(bytes: Array[Byte]): Unit = append(bytes, 0, bytes.length)

  def append(bytes: Array[Byte], offset: Int, length: Int): Unit =
    for (i <- offset until offset + length) {
      buffer.write(bytes(i))
      if (bytes(i) == '\n') {
        line(takeBuffer())
      }
    }

  /** Pass the bytes appended since the last line ending, if any, as a line without an ending. */
  def flush(): Unit =
    if (buffer.size > 0) {
      line(takeBuffer())
    }

  private def takeBuffer(): Array[Byte] = {
    val bytes = buffer.toByteArray
    buffer.reset()
    bytes
  }
}

object LineSplitter {

  def split(bytes: Array[Byte]): Seq[Array[Byte]] = {
    val lines = Vector.newBuilder[Array[Byte]]
    val splitter = new LineSplitter(lines += _)
    splitter.append(bytes)
    splitter.flush()
    lines.result()
  }
}
