package org.scalatest.mill

import java.nio.file.Path

private[mill] opaque type PathUnderModule = Seq[String]

private[mill] object PathUnderModule {

  def apply(segments: String*): PathUnderModule = segments

  extension (path: PathUnderModule) {

    def segments: Seq[String] = path

    def resolve(segment: String): PathUnderModule = path :+ segment

    def render: String = path.mkString("/")

    def under(moduleFolder: Path): Path = path.foldLeft(moduleFolder)(subfolder)
  }

  // A segment can be a class name from the module's `testForkGrouping`, which nothing checks, so `..` or an absolute
  // path would otherwise put a folder outside the module folder.
  private def subfolder(folder: Path, name: String): Path = {
    val subfolder = folder.resolve(name)
    require(
      subfolder.getParent == folder && subfolder.getFileName.toString == name && name != "." && name != "..",
      s"`$name` must name one folder directly inside $folder"
    )
    subfolder
  }
}
