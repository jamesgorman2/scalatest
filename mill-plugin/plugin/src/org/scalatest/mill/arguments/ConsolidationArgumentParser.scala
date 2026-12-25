package org.scalatest.mill.arguments

import org.scalatest.arguments.RawArguments
import org.scalatest.mill.ScalatestCommandException

import scala.annotation.tailrec

private[mill] type ConsolidationArgumentParseResult = Option[Either[ScalatestCommandException, (ConsolidationArguments, RawArguments)]]

private[mill] trait SingleConsolidationArgumentParser {

  /** @return `None` where the first raw argument is not one that this parser parses */
  def apply(rawArguments: RawArguments, parsedArguments: ConsolidationArguments): ConsolidationArgumentParseResult
}

private[mill] trait PrefixMatchingParser extends SingleConsolidationArgumentParser {
  val flag: String

  def apply(rawArguments: RawArguments, parsedArguments: ConsolidationArguments): ConsolidationArgumentParseResult = rawArguments match {
    case head +: tail if head.startsWith(flag) => parse(head.substring(flag.length), tail, parsedArguments)
    case _ => None
  }

  protected def parse(value: String, followingArguments: RawArguments, parsedArguments: ConsolidationArguments): ConsolidationArgumentParseResult
}

/** Parse the arguments of `scalatest/test` itself, which come before any `--`. */
private[mill] final class ConsolidationArgumentParser(parsers: SingleConsolidationArgumentParser*) {

  def parse(rawArguments: RawArguments): Either[ScalatestCommandException, ConsolidationArguments] = {
    @tailrec
    def loop(remaining: RawArguments, parsed: ConsolidationArguments): Either[ScalatestCommandException, ConsolidationArguments] =
      if (remaining.isEmpty)
        Right(parsed)
      else
        parsers.iterator.flatMap(_(remaining, parsed)).nextOption() match {
          case Some(Right((newParsed, newRemaining))) => loop(newRemaining, newParsed)
          case Some(Left(failure)) => Left(failure)
          case None => Left(ScalatestCommandException.UnexpectedArgument(remaining.head))
        }

    loop(rawArguments, ConsolidationArguments())
  }
}
