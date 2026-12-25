package org.scalatest.arguments

import org.scalatest.arguments.SuiteSuffixArgument.Parser.flag

import java.util.regex.{ Pattern, PatternSyntaxException }
import scala.util.control.Exception.catching

case class SuiteSuffixArgument(suffixes: Seq[String]) extends Argument {
  lazy val args: Seq[String] = suffixes.flatMap(Seq(flag, _))

  private def append(suffix: String): SuiteSuffixArgument = SuiteSuffixArgument(suffixes :+ suffix)
}

object SuiteSuffixArgument {

  def from(suffix: String): SuiteSuffixArgument = SuiteSuffixArgument(Seq(suffix))

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case suffix +: _ if !isPattern(suffix) =>
          ArgumentParser.invalid(flag, Seq(suffix), "Suffix must be a valid regular expression")
        case suffix +: tail =>
          Some(
            parsedArguments.copy(
              suiteSuffixArgument = parsedArguments.suiteSuffixArgument
                .map(_.append(suffix))
                .orElse(Some(SuiteSuffixArgument.from(suffix)))) ->
              tail
          )
        case _ =>
          ArgumentParser.missingValue(flag, "suffix")
      }

    private def isPattern(suffix: String): Boolean =
      catching(classOf[PatternSyntaxException]).opt(Pattern.compile(s".*($suffix)$$")).isDefined
  }

  object Parser {
    val flag: String = "-q"
  }
}
