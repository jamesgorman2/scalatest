package org.scalatest.arguments

import org.scalatest.arguments.SlowpokeArgument.Parser.flag

import scala.util.control.Exception.catching

case class SlowpokeArgument(delaySeconds: Int, periodSeconds: Int) extends Argument {
  lazy val args: Seq[String] = Seq(flag, delaySeconds.toString, periodSeconds.toString)
}

object SlowpokeArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      followingArguments match {
        case delay +: _ if !isInteger(delay) =>
          ArgumentParser.invalid(flag, Seq(delay), s"$flag must be followed by a valid integer specifying the delay, but got: $delay")
        case delay +: period +: _ if !isInteger(period) =>
          ArgumentParser.invalid(
            flag,
            Seq(delay, period),
            s"$flag must be followed by two valid integers, the second specifying the period, but got: $period"
          )
        case delay +: period +: tail =>
          // The runner uses the first -W and ignores the rest.
          val slowpokeArgument = parsedArguments.slowpokeArgument.getOrElse(SlowpokeArgument(delay.toInt, period.toInt))
          Some(parsedArguments.copy(slowpokeArgument = Some(slowpokeArgument)) -> tail)
        case delay +: _ =>
          ArgumentParser.invalid(flag, Seq(delay), s"$flag must be followed by two valid integers, the second specifying the period")
        case _ =>
          ArgumentParser.invalid(flag, Seq.empty, s"$flag must be followed by a valid integer specifying the delay")
      }

    private def isInteger(value: String): Boolean = catching(classOf[NumberFormatException]).opt(value.toInt).isDefined
  }

  object Parser {
    val flag: String = "-W"
  }
}
