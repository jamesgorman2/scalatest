package org.scalatest.mill

import java.nio.file.Files
import java.nio.file.Path

private[mill] object TemporaryFolder {

  def within[A](prefix: String)(test: Path => A): A = {
    val folder = Files.createTempDirectory(prefix)
    try {
      test(folder)
    } finally {
      Folder.delete(folder)
    }
  }
}
