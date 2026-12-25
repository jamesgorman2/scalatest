package org.scalatest.arguments

import scala.util.matching.Regex

object QuotedValueList {

  private val windowsRoot: Regex = """(?i)\\|[a-z]:\\""".r

  /**
   * Renders each value as its own argument after `flag`, so that `parse` gives the value back.
   */
  def args(flag: String, values: Iterable[String]): Seq[String] =
    values.toSeq.flatMap(value => Seq(flag, escapeValue(value)))

  private def escapeValue(value: String): String =
    value.flatMap(character => if (character.isWhitespace) s"\\$character" else character.toString)

  /**
   * Splits a value at its whitespace. A backslash before whitespace keeps the whitespace in the token, except in a token
   * that names a Windows root directory, such as `c:\`.
   */
  private def split(value: String): List[String] = {
    val (tokens, lastToken) =
      value.foldLeft((List.empty[String], "")) {
        case ((tokens, token), character) if !character.isWhitespace => (tokens, token + character)
        case ((tokens, token), character) if escapesWhitespace(token) => (tokens, token.dropRight(1) + character)
        case ((tokens, ""), _) => (tokens, "")
        case ((tokens, token), _) => (token :: tokens, "")
      }
    (lastToken :: tokens).filter(_.nonEmpty).reverse
  }

  /**
   * Splits the value that follows `flag` and gives the values to `toResult`. A value of only whitespace is invalid, and
   * a missing value is reported by its `valueName`.
   */
  def parse(
    flag:          String,
    valueName:     String,
    arguments:     RawArguments,
    toResult:      Seq[String] => Arguments.Parsed
  ): ArgumentParseResult =
    arguments match {
      case value +: _ if value.forall(_.isWhitespace) =>
        ArgumentParser.invalid(flag, Seq(value), "The argument string must actually include some non-whitespace characters.")
      case value +: tail =>
        Some(toResult(split(value)) -> tail)
      case _ =>
        ArgumentParser.missingValue(flag, valueName)
    }

  private def escapesWhitespace(token: String): Boolean = token.endsWith("\\") && !windowsRoot.matches(token)
}
