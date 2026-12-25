package org.scalatest.arguments

import org.scalatest.Assertion
import org.scalatest.matchers.should.Matchers

trait ArgumentParsing { this: Matchers =>

  protected def parse(arguments: String*): Arguments = ArgumentParser.default.split(arguments.toList)

  protected def parsed(arguments: String*): Arguments.Parsed =
    parse(arguments*) match {
      case parsedArguments: Arguments.Parsed => parsedArguments
      case failure => fail(s"${arguments.mkString(" ")} did not parse: $failure")
    }

  protected def rendersArgsThatParseBack(arguments: String*): Assertion = {
    val original = parsed(arguments*)
    parse(original.args*) shouldBe original
  }
}
