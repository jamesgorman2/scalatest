package org.scalatest.mill

import scala.collection.mutable

/** The tests of sample suites that have run, in the order they ran. */
private[mill] final class TestsRun {

  private val ran = mutable.Buffer.empty[(String, String)]

  def record(suite: String, test: String): Unit = synchronized(ran += suite -> test)

  /** The name of each test that ran. */
  def names: Seq[String] = synchronized(ran.toSeq.map((_, test) => test))

  /** Each test that ran, as `<suite>.<test>`. */
  def suiteTests: Seq[String] = synchronized(ran.toSeq.map((suite, test) => s"$suite.$test"))

  /** How many times each of the tests, given as `<suite>.<test>`, ran. */
  def timesEachRan(suiteTestsAsked: Seq[String]): Map[String, Int] = {
    val ranSoFar = suiteTests
    suiteTestsAsked.map(suiteTest => suiteTest -> ranSoFar.count(_ == suiteTest)).toMap
  }
}
