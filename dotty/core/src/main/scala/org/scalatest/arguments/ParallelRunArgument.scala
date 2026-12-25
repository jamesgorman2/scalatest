package org.scalatest.arguments

import org.scalatest.arguments.ParallelRunArgument.ThreadCount

case class ParallelRunArgument(sortsSuites: Boolean, threadCount: ThreadCount) extends Argument {
  lazy val args: Seq[String] = Seq(ParallelRunArgument.Parser.flag + (if (sortsSuites) "S" else "") + threadCount.characters)

  /** The runner takes its concurrency from the first `-P` that sorts suites or gives a thread count. */
  private def updatedBy(later: ParallelRunArgument): ParallelRunArgument =
    if (this == ParallelRunArgument.default) later else this
}

object ParallelRunArgument {

  enum ThreadCount {
    case Default
    case Unbounded
    case Fixed(count: Int)

    def characters: String =
      this match {
        case ThreadCount.Default => ""
        case ThreadCount.Unbounded => "C"
        case ThreadCount.Fixed(count) => count.toString
      }
  }

  val default: ParallelRunArgument = ParallelRunArgument(sortsSuites = false, ThreadCount.Default)

  class Parser extends PrefixMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      argumentFrom(value) match {
        case Right(argument) =>
          Some(
            parsedArguments.copy(parallelRunArgument = Some(parsedArguments.parallelRunArgument.fold(argument)(_.updatedBy(argument)))) ->
              followingArguments
          )
        case Left(failure) =>
          failure
      }

    private def argumentFrom(value: String): Either[ArgumentParseResult, ParallelRunArgument] =
      value match {
        case "" => Right(default)
        case "S" => Right(ParallelRunArgument(sortsSuites = true, ThreadCount.Default))
        case "C" => Right(ParallelRunArgument(sortsSuites = false, ThreadCount.Unbounded))
        case "SC" | "CS" => Right(ParallelRunArgument(sortsSuites = true, ThreadCount.Unbounded))
        case _ =>
          val sortsSuites = value.startsWith("S")
          val count = value.stripPrefix("S")
          // The runner treats characters that are neither S, C nor a thread count as no characters at all.
          if (!count.matches("-?\\d+"))
            Right(default)
          else
            count.toIntOption match {
              case Some(threads) if threads > 0 => Right(ParallelRunArgument(sortsSuites, ThreadCount.Fixed(threads)))
              case Some(_) => Left(ArgumentParser.invalid(flag, Seq(value), s"$flag with negative or zero thread number is invalid, please pass in a positive thread number instead."))
              case None => Left(ArgumentParser.invalid(flag, Seq(value), "Thread count is too large"))
            }
      }
  }

  object Parser {
    val flag: String = "-P"
  }
}
