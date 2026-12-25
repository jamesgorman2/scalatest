package org.scalatest.arguments

object SuiteOrPackageName {

  def parse(
    flag:      String,
    arguments: RawArguments,
    toResult:  String => Arguments.Parsed
  ): ArgumentParseResult =
    arguments match {
      case name +: _ if name.startsWith("-") =>
        ArgumentParser.invalid(flag, Seq(name), s"Expecting a Suite class name or package name to follow $flag, but got: $name")
      case name +: tail =>
        Some(toResult(name) -> tail)
      case _ =>
        ArgumentParser.invalid(flag, Seq.empty, s"Last element must be a Suite class name or package name, not a $flag.")
    }
}
