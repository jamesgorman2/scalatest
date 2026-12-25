package org.scalatest.arguments

import org.scalatest.arguments.MemoryReporterArgument.Parser.flag

case class MemoryReporterArgument(fileNames: Seq[String]) extends Argument {
  lazy val args: Seq[String] = fileNames.flatMap(Seq(flag, _))

  private def append(fileName: String): MemoryReporterArgument = MemoryReporterArgument(fileNames :+ fileName)
}

object MemoryReporterArgument {

  def from(fileName: String): MemoryReporterArgument = MemoryReporterArgument(Seq(fileName))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case fileName +: _ if ArgumentParser.isTooShort(fileName) =>
          ArgumentParser.tooShort(flag, flag, Seq(fileName))
        case fileName +: tail =>
          Some(
            parsedArguments.copy(
              memoryReporterArgument = parsedArguments.memoryReporterArgument
                .map(_.append(fileName))
                .orElse(Some(MemoryReporterArgument.from(fileName)))) ->
              tail
          )
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag needs to be followed by a file name arg: ")
      }
  }

  object Parser {
    val flag: String = "-M"
  }
}
