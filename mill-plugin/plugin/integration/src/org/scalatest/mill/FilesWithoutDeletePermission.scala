package org.scalatest.mill

import java.nio.file.Files
import scala.collection.mutable

final class FilesWithoutDeletePermission {

  private val written: mutable.Buffer[os.Path] = mutable.Buffer.empty

  def write(file: os.Path, text: String): Unit = {
    os.write(file, text)
    written += file
    Files.setAttribute(file.toNIO, "dos:readonly", true)
  }

  def restoreDeletePermission(): Unit = {
    written.filter(os.exists(_)).foreach(file => Files.setAttribute(file.toNIO, "dos:readonly", false))
    written.clear()
  }
}
