package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.events.TestClassName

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

  def className: TestClassName = TestClassName(s"samples.$name")

  /** This suite, holding only the tests whose names contain the text, as ScalaTest's `-z` keeps them. */
  def keepingTestsWhoseNamesContain(text: String): SampleSuite = copy(tests = tests.filter(_.name.contains(text)))

  private val id: String = s"""[{"suiteId":"$name","index":0}]"""

  /** This suite, with `test` in place of its test of the same name. */
  def withTest(test: SampleTest): SampleSuite = {
    require(tests.exists(_.name == test.name), s"the suite $name holds no test ${test.name}")
    copy(tests = tests.map(existing => if (existing.name == test.name) test else existing))
  }

  def withTestFailing(test: String): SampleSuite = withTest(SampleTest(test, failureMessage = Some(s"$name.$test fails as the scenario asks")))

  private def testId(test: SampleTest): String = s"""[{"suiteId":"$name","index":0},{"test":"${test.name}"}]"""

  private def structureNodes: Seq[String] =
    s"""{"id":$id,"kind":"suite","name":"$name","suiteId":"$name","className":"$name"}""" +:
      tests.zipWithIndex.map { (test, position) =>
        s"""{"id":${testId(test)},"kind":"test","parent":$id,"position":$position,"name":"${test.name}","label":"- ${test.name}"}"""
      }

  private def run(): Seq[String] = {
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

  def holdingOneTest(name: String): SampleSuite = SampleSuite(name, Seq(SampleTest("t")))

  /** A suite whose one test, each time it runs, does what `run` does, and succeeds. */
  def holdingOneTestThatRuns(name: String)(run: => Unit): SampleSuite =
    SampleSuite(
      name,
      Seq(SampleTest.running("t") {
        run
        None
      })
    )

  private def withFastAndSlowSucceeding(name: String): SampleSuite = SampleSuite(name, Seq(SampleTest("fast"), SampleTest("slow")))

  /** alpha.test's suites Alpha1 and Alpha2, and beta.test's suite Beta1. */
  val ofAlphaTestAndBetaTest: Seq[(String, Seq[SampleSuite])] = Seq(
    "alpha.test" -> Seq(withFastAndSlowSucceeding("Alpha1"), withFastAndSlowSucceeding("Alpha2")),
    "beta.test" -> Seq(withFastAndSlowSucceeding("Beta1"))
  )

  def addRun(consolidation: Consolidation, module: ModuleName, suites: Seq[SampleSuite]): Unit =
    consolidation.addRun(module) { feed =>
      run(suites).foreach(line => feed.add(RunEvent.decode(line)))
      suites.flatMap(_.tests).flatMap(_.stdoutLines).foreach(line => feed.add(CapturedLine.Stdout(line)))
    }

  /** Runs each test of the suites, and gives the run's event log. */
  def run(suites: Seq[SampleSuite]): Seq[String] = {
    val timeStamps = Iterator.from(1)
    eventLogOf(suites, suites.flatMap(_.run()), () => timeStamps.next().toLong)
  }

  def runTimed(suites: Seq[SampleSuite], now: () => Instant): Seq[String] = {
    val runStarting = s""""event":"RunStarting","testCount":${suites.map(_.tests.size).sum},"configMap":{}"""
    eventLogOf(suites, (runStarting +: suites.flatMap(_.run())) :+ """"event":"RunCompleted"""", () => now().toEpochMilli)
  }

  private def eventLogOf(suites: Seq[SampleSuite], events: Seq[String], timeStamp: () => Long): Seq[String] = {
    val structure = s"""{"item":"structure","nodes":[${suites.flatMap(_.structureNodes).mkString(",")}]}"""
    val stampedEvents = events.map(event => s"""{"item":"event",$event,"threadName":"main","timeStamp":${timeStamp()}}""")
    (EventLogs.runStarted +: structure +: stampedEvents) :+ EventLogs.runEndedCompleted
  }
}
