package org.scalatest.mill

import org.scalatest.Tag
import org.scalatest.mill.tags.AreaTag

enum HumanReadableOutputPlace {
  case OnStdout
  case InFile(path: os.SubPath)

  def name: String =
    this match {
      case OnStdout => "stdout"
      case InFile(path) => s"the file $path"
    }

  def location: String =
    this match {
      case OnStdout => "on stdout"
      case InFile(path) => s"in the file $path"
    }

  // A file is written by the output files' code, which both the Json and the HumanReadable area cover.
  def areaTags: Seq[Tag] =
    this match {
      case OnStdout => Nil
      case InFile(_) => Seq(AreaTag.Json, AreaTag.HumanReadable)
    }

  def areaTagsBeyond(suiteTag: AreaTag): Seq[Tag] = areaTags.filterNot(_ == suiteTag)

  def trimmedUncolouredLines(build: FixtureBuild, result: TestCommandResult): Seq[String] =
    this match {
      case OnStdout => result.trimmedHumanReadableLines
      case InFile(path) => build.humanReadableOutputFile(path).trimmedUncolouredLines
    }

  def colourMarkedLines(build: FixtureBuild, result: TestCommandResult): Seq[String] =
    this match {
      case OnStdout => result.colourMarkedHumanReadableLines
      case InFile(path) => build.humanReadableOutputFile(path).colourMarkedLines
    }
}

object HumanReadableOutputPlace {

  val InTestsTxt: HumanReadableOutputPlace = InFile(HumanReadableOutputFile.testsTxt)
}
