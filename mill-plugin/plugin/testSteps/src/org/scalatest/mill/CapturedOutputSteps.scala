package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait CapturedOutputSteps { this: GivenWhenThen & should.Matchers =>

  protected def shouldHaveTheLineCapturedAgainstIt(keyword: String => Unit, linesCapturedAgainst: String => Seq[String], module: String, line: String): Unit = {
    keyword(s"`$module` should have the line `$line` captured against it")
    linesCapturedAgainst(module) should contain(line)
  }

  protected def shouldNotHaveTheLineCapturedAgainstIt(keyword: String => Unit, linesCapturedAgainst: String => Seq[String], module: String, line: String): Unit = {
    keyword(s"`$module` should not have the line `$line` captured against it")
    linesCapturedAgainst(module) should not contain line
  }
}
