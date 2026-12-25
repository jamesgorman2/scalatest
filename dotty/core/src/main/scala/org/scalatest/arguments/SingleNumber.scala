package org.scalatest.arguments

import scala.util.control.Exception.catching

object SingleNumber {

  def parse[N](
    flag:         String,
    arguments:    RawArguments,
    alreadyGiven: Boolean,
    toNumber:     String => N,
    toResult:     N => Arguments.Parsed
  ): ArgumentParseResult =
    arguments match {
      case value +: tail =>
        catching(classOf[NumberFormatException]).opt(toNumber(value)) match {
          case None =>
            ArgumentParser.invalid(flag, Seq(value), s"$flag must be followed by a number, but '$value' is not a number.")
          case Some(_) if alreadyGiven =>
            ArgumentParser.invalid(flag, Seq(value), s"Only one $flag can be specified.")
          case Some(number) =>
            Some(toResult(number) -> tail)
        }
      case _ =>
        ArgumentParser.invalid(flag, Seq.empty, s"Last element must be a number, not a $flag.")
    }
}
