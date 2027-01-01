package org.scalatest.mill

import java.io.BufferedWriter
import java.io.Writer
import java.util.concurrent.ConcurrentHashMap
import org.scalatest.mill.output.files.FileWriter

/** Opens real files. The test chooses when a file can no longer be opened or written. */
private[mill] final class BreakableFiles {

  private val errors = new ConcurrentHashMap[os.Path, Throwable]

  /** Until `repair` is called, opening the file or writing to it throws the error. */
  def breakWith(path: os.Path, error: Throwable): Unit = errors.put(path, error)

  def repair(path: os.Path): Unit = errors.remove(path)

  def open(path: os.Path): BufferedWriter = {
    throwErrorOf(path)
    new BufferedWriter(new BreakableWriter(FileWriter.openNew(path), () => throwErrorOf(path)))
  }

  private def throwErrorOf(path: os.Path): Unit = Option(errors.get(path)).foreach(throw _)
}

private final class BreakableWriter(file: Writer, throwIfBroken: () => Unit) extends Writer {

  def write(characters: Array[Char], offset: Int, length: Int): Unit = {
    throwIfBroken()
    file.write(characters, offset, length)
  }

  def flush(): Unit = {
    throwIfBroken()
    file.flush()
  }

  def close(): Unit = file.close()
}
