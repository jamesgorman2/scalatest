package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent

/** @param failureWhenRun runs the test, and gives the message it fails with, or none where it succeeds */
private[mill] final class SampleTest(val name: String, val stdoutLines: Seq[String], failureWhenRun: () => Option[String]) {

  def run(): Option[String] = failureWhenRun()
}

private[mill] object SampleTest {

  def apply(name: String, failureMessage: Option[String] = None, stdoutLines: Seq[String] = Nil): SampleTest =
    new SampleTest(name, stdoutLines, () => failureMessage)

  /** A test that, each time it runs, does what `run` does, and fails with the message `run` gives, where it gives one. */
  def running(name: String)(run: => Option[String]): SampleTest = new SampleTest(name, Nil, () => run)
}

private[mill] final case class SampleSuite(name: String, tests: Seq[SampleTest]) {

  private val id: String = s"""[{"suiteId":"$name","index":0}]"""

  private def testId(test: SampleTest): String = s"""[{"suiteId":"$name","index":0},{"test":"${test.name}"}]"""

  private def structureNodes: Seq[String] =
    s"""{"id":$id,"kind":"suite","name":"$name","suiteId":"$name","className":"$name"}""" +:
      tests.zipWithIndex.map { (test, position) =>
        s"""{"id":${testId(test)},"kind":"test","parent":$id,"position":$position,"name":"${test.name}","label":"- ${test.name}"}"""
      }

  private def events: Seq[String] = {
    val testEvents = tests.flatMap { test =>
      val ended = test.run().fold(""""event":"TestSucceeded"""")(message => s""""event":"TestFailed","message":"$message"""")
      Seq(s""""node":${testId(test)},"executions":[1,1],"event":"TestStarting"""", s""""node":${testId(test)},"executions":[1,1],$ended""")
    }
    (s""""node":$id,"executions":[1],"event":"SuiteStarting"""" +: testEvents) :+ s""""node":$id,"executions":[1],"event":"SuiteCompleted""""
  }
}

private[mill] object SampleSuite {

  val stackSuite: SampleSuite = SampleSuite("StackSuite", Seq(SampleTest("pushes"), SampleTest("pops", failureMessage = Some("the stack was empty"))))

  val calculatorSuite: SampleSuite = SampleSuite("CalculatorSuite", Seq(SampleTest("adds two numbers", stdoutLines = Seq("dividing now"))))

  def withFastAndSlowSucceeding(name: String): SampleSuite = SampleSuite(name, Seq(SampleTest("fast"), SampleTest("slow")))

  def addRun(consolidation: Consolidation, module: ModuleName, suites: Seq[SampleSuite]): Unit =
    consolidation.addRun(module) { feed =>
      eventLog(suites).foreach(line => feed.add(RunEvent.decode(line)))
      suites.flatMap(_.tests).flatMap(_.stdoutLines).foreach(line => feed.add(CapturedLine.Stdout(line)))
    }

  def eventLog(suites: Seq[SampleSuite]): Seq[String] = {
    val structure = s"""{"item":"structure","nodes":[${suites.flatMap(_.structureNodes).mkString(",")}]}"""
    val events = suites.flatMap(_.events).zipWithIndex.map { (event, index) =>
      s"""{"item":"event",$event,"threadName":"main","timeStamp":${index + 1}}"""
    }
    (EventLogs.runStarted +: structure +: events) :+ EventLogs.runEndedCompleted
  }
}
