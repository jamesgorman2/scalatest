package org.scalatest.mill

import org.scalatest.Assertions.fail
import org.scalatest.arguments.ArgumentParser
import org.scalatest.arguments.Arguments
import org.scalatest.mill.arguments.TestArguments
import org.scalatest.tools.Framework

private[mill] object ParsedScalaTestArguments {

  /** ScalaTest arguments, parsed as ScalaTest's sbt `Framework`, which runs the tests under Mill, parses them. */
  def of(arguments: String*): Arguments.Parsed = parsedBy(Framework.argumentParser, arguments)

  /** ScalaTest arguments, parsed as `scalatest/test` parses its test arguments. Unlike `Framework`, it takes `-s`. */
  def ofScalatestCommand(arguments: String*): Arguments.Parsed = parsedBy(TestArguments.defaultParser, arguments)

  private def parsedBy(parser: ArgumentParser, arguments: Seq[String]): Arguments.Parsed =
    parser.split(arguments) match {
      case parsed: Arguments.Parsed => parsed
      case failure => fail(s"${arguments.mkString(" ")} did not parse: $failure")
    }
}
