package org.scalatest.arguments

import org.scalactic.Prettifier
import org.scalatest.Resources
import org.scalatest.tools.{
  FilterInfoProvided,
  FilterMarkupProvided,
  FilterScopeClosed,
  FilterScopeOpened,
  FilterScopePending,
  FilterSuiteCompleted,
  FilterSuiteStarting,
  FilterTestIgnored,
  FilterTestPending,
  FilterTestStarting,
  FilterTestSucceeded,
  PresentAllDurations,
  PresentFilePathname,
  PresentFullStackTraces,
  PresentJson,
  PresentReminderWithFullStackTraces,
  PresentReminderWithShortStackTraces,
  PresentReminderWithoutCanceledTests,
  PresentReminderWithoutStackTraces,
  PresentShortStackTraces,
  PresentUnformatted,
  PresentWithoutColor,
  ReporterConfigParam
}

object ReporterConfigParams {

  private val removedCharacters: Set[Char] = Set('Y', 'Z', 'B', 'A')

  private val byCharacter: Map[Char, ReporterConfigParam] = Map(
    'I' -> PresentReminderWithoutStackTraces,
    'T' -> PresentReminderWithShortStackTraces,
    'G' -> PresentReminderWithFullStackTraces,
    'K' -> PresentReminderWithoutCanceledTests,
    'N' -> FilterTestStarting,
    'C' -> FilterTestSucceeded,
    'X' -> FilterTestIgnored,
    'E' -> FilterTestPending,
    'H' -> FilterSuiteStarting,
    'L' -> FilterSuiteCompleted,
    'O' -> FilterInfoProvided,
    'P' -> FilterScopeOpened,
    'Q' -> FilterScopeClosed,
    'R' -> FilterScopePending,
    'M' -> FilterMarkupProvided,
    'W' -> PresentWithoutColor,
    'F' -> PresentFullStackTraces,
    'S' -> PresentShortStackTraces,
    'D' -> PresentAllDurations,
    'U' -> PresentUnformatted,
    'V' -> PresentFilePathname,
    'J' -> PresentJson,
  )

  /**
   * Parses every character before checking support, and checks support in the order of `unsupported`, each paired
   * with the message that rejects it.
   */
  def parse(
    flag:        String,
    characters:  String,
    unsupported: Seq[(ReporterConfigParam, String)]
  ): Either[ArgumentParseResult, Seq[ReporterConfigParam]] =
    characters
      .foldLeft[Either[ArgumentParseResult, Seq[ReporterConfigParam]]](Right(Seq.empty)) { (parsed, character) =>
        parsed.flatMap(params => paramFor(flag, characters, character).map(params :+ _))
      }
      .flatMap(params => rejectUnsupported(flag, characters, params, unsupported))

  def characters(params: Seq[ReporterConfigParam]): String = params.map(_.character).mkString

  private def paramFor(flag: String, characters: String, character: Char): Either[ArgumentParseResult, ReporterConfigParam] =
    if (removedCharacters.contains(character))
      Left(
        ArgumentParser.invalid(
          flag,
          Seq(characters),
          s"Use of $character was deprecated in ScalaTest 1.0 and removed in 1.5. Please check the Scaladoc documentation " +
            "of org.scalatest.Runner for information on valid Reporter config parameters."
        )
      )
    else
      byCharacter.get(character).toRight(
        ArgumentParser.invalid(
          flag,
          Seq(characters),
          Resources.invalidConfigOption(String.valueOf(character)) + Prettifier.lineSeparator +
            Resources.probarg(flag + characters) + Prettifier.lineSeparator
        )
      )

  private def rejectUnsupported(
    flag:        String,
    characters:  String,
    params:      Seq[ReporterConfigParam],
    unsupported: Seq[(ReporterConfigParam, String)]
  ): Either[ArgumentParseResult, Seq[ReporterConfigParam]] =
    unsupported.collectFirst { case (param, message) if params.contains(param) => message } match {
      case Some(message) => Left(ArgumentParser.invalid(flag, Seq(characters), message))
      case None => Right(params)
    }
}
