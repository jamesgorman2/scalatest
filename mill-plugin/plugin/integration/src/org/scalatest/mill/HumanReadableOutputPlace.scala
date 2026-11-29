package org.scalatest.mill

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
