package org.scalatest.mill

import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import scala.util.Using

private[mill] object Folder {

  /** Deletes the folder with all it holds. A link inside it is deleted, not what it points to. */
  def delete(folder: Path): Unit =
    Using.resource(Files.walk(folder))(paths => paths.sorted(Comparator.reverseOrder()).forEach(path => Files.delete(path)))
}
