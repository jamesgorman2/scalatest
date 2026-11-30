package org.scalatest.mill

import java.nio.file.Path

private[mill] opaque type PathUnderModule = Seq[String]

private[mill] object PathUnderModule {

  def apply(segments: String*): PathUnderModule = segments

  extension (path: PathUnderModule) {

    def segments: Seq[String] = path

    def resolve(segment: String): PathUnderModule = path :+ segment

    def render: String = path.mkString("/")

    def under(moduleFolder: Path): Path = path.foldLeft(moduleFolder)(_.resolve(_))
  }
}
