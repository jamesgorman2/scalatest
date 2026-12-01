package org.scalatest.mill

import java.nio.file.Path
import scala.collection.mutable

private[mill] final class InMemoryEventLogFiles {

  private val files = mutable.Map.empty[Path, InMemoryEventLogFile]
  private val writtenPaths = mutable.ArrayBuffer.empty[Path]

  def at(path: Path): EventLogFile = fileAt(path)

  def append(path: Path, text: String): Unit = {
    synchronized {
      if (!writtenPaths.contains(path)) {
        writtenPaths += path
      }
    }
    fileAt(path).append(text)
  }

  /** The paths of the files written, in the order each was first written. */
  def written: Seq[Path] = synchronized(writtenPaths.toSeq)

  def text(path: Path): String = fileAt(path).text

  /** Deletes every file inside the folder, as clearing a module folder deletes the event logs an earlier run left in it. */
  def deleteInside(folder: Path): Unit =
    synchronized {
      files.filterInPlace((path, _) => !path.startsWith(folder))
      writtenPaths.filterInPlace(!_.startsWith(folder))
    }

  private def fileAt(path: Path): InMemoryEventLogFile = synchronized(files.getOrElseUpdate(path, InMemoryEventLogFile()))
}
