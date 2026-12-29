package org.scalatest.arguments

import org.scalatest.arguments.WorkerHaltOnFailureArgument.Parser.flag

case class WorkerHaltOnFailureArgument() extends Argument {
  lazy val args: Seq[String] = Seq(flag)
}

object WorkerHaltOnFailureArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      Some(parsedArguments.copy(workerHaltOnFailureArgument = Some(WorkerHaltOnFailureArgument())) -> followingArguments)
  }

  object Parser {
    val flag: String = "--worker-halt-on-failure"
  }
}
