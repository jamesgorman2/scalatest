package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.events.TestClassName

/**
 * @param failureWhenRun runs the test, and gives the message it fails with, or does not give a message where it
 *                       succeeds
 * @param tags the test's tags, such as `samples.Slow`
 */
private[mill] final class SampleTest(
    val name: String,
    val stdoutLines: Seq[String],
    failureWhenRun: () => Option[String],
    val hasClosingEvent: Boolean = true,
    val tags: Set[TagName] = Set.empty
) {

  def run(): Option[String] = failureWhenRun()

  /** This test, which each time it runs also does what `effect` does, first. */
  def alsoRunning(effect: => Unit): SampleTest =
    new SampleTest(
      name,
      stdoutLines,
      () => {
        effect
        failureWhenRun()
      },
      hasClosingEvent,
      tags
    )

  def taggedAs(tag: TagName): SampleTest = new SampleTest(name, stdoutLines, failureWhenRun, hasClosingEvent, tags + tag)
}

private[mill] object SampleTest {

  def apply(name: String, failureMessage: Option[String] = None, stdoutLines: Seq[String] = Nil): SampleTest =
    new SampleTest(name, stdoutLines, () => failureMessage)

  /** A test that succeeds, and each time it runs, does what `run` does. */
  def running(name: String)(run: => Unit): SampleTest = SampleTest(name).alsoRunning(run)

  def withoutClosingEvent(name: String): SampleTest = new SampleTest(name, Nil, () => None, hasClosingEvent = false)
}

private[mill] final case class SampleSuite(name: String, tests: Seq[SampleTest]) {

  def className: TestClassName = TestClassName(s"samples.$name")

  /** This suite, holding only the tests whose names contain the text, as ScalaTest's `-z` keeps them. */
  def keepingTestsWhoseNamesContain(text: String): SampleSuite = copy(tests = tests.filter(_.name.contains(text)))

  /** This suite, holding only the tests tagged with one or more of the tags, as ScalaTest's `-n` keeps them. */
  def keepingTestsTaggedWithAnyOf(tags: Seq[TagName]): SampleSuite = copy(tests = tests.filter(test => tags.exists(test.tags.contains)))

  /** This suite, whose every test records in `testsRun` each time it runs. */
  def recordingRunsIn(testsRun: TestsRun): SampleSuite = copy(tests = tests.map(test => test.alsoRunning(testsRun.record(name, test.name))))

  private val id: String = s"""[{"suiteId":"$name","index":0}]"""

  /** This suite, with `test` in place of its test of the same name. */
  def withTest(test: SampleTest): SampleSuite = {
    require(tests.exists(_.name == test.name), s"the suite $name does not hold the test ${test.name}")
    copy(tests = tests.map(existing => if (existing.name == test.name) test else existing))
  }

  def withTestFailing(test: String): SampleSuite = withTest(SampleTest(test, failureMessage = Some(s"$name.$test fails as the scenario asks")))

  private def testId(test: SampleTest): String = s"""[{"suiteId":"$name","index":0},{"test":"${test.name}"}]"""

  private def structureNodes: Seq[String] =
    s"""{"id":$id,"kind":"suite","name":"$name","suiteId":"$name","className":"${className.value}"}""" +:
      tests.zipWithIndex.map { (test, position) =>
        s"""{"id":${testId(test)},"kind":"test","parent":$id,"position":$position,"name":"${test.name}","label":"- ${test.name}"}"""
      }

  private def run(): Seq[String] = {
    val testEvents = tests.flatMap { test =>
      val ended = test.run().fold(""""event":"TestSucceeded"""")(message => s""""event":"TestFailed","message":"$message"""")
      val nodeFields = s""""node":${testId(test)},"executions":[1,1]"""
      val started = s"""$nodeFields,"event":"TestStarting""""
      if (test.hasClosingEvent) Seq(started, s"$nodeFields,$ended") else Seq(started)
    }
    (s""""node":$id,"executions":[1],"event":"SuiteStarting"""" +: testEvents) :+ s""""node":$id,"executions":[1],"event":"SuiteCompleted""""
  }
}

private[mill] object SampleSuite {

  val stackSuite: SampleSuite = SampleSuite("StackSuite", Seq(SampleTest("pushes"), SampleTest("pops", failureMessage = Some("the stack was empty"))))

  val calculatorSuite: SampleSuite = SampleSuite("CalculatorSuite", Seq(SampleTest("adds two numbers", stdoutLines = Seq("dividing now"))))

  def stackSuiteHoldingOnly(test: String): SampleSuite = SampleSuite("StackSuite", Seq(SampleTest(test)))

  def holdingOneTest(name: String): SampleSuite = SampleSuite(name, Seq(SampleTest("t")))

  /** A suite whose one test, each time it runs, does what `run` does, and succeeds. */
  def holdingOneTestThatRuns(name: String)(run: => Unit): SampleSuite = SampleSuite(name, Seq(SampleTest.running("t")(run)))

  private def withFastAndSlowSucceeding(name: String): SampleSuite = SampleSuite(name, Seq(SampleTest("fast"), SampleTest("slow")))

  /** alpha.test's suites Alpha1 and Alpha2, and beta.test's suite Beta1. */
  val ofAlphaTestAndBetaTest: Seq[(String, Seq[SampleSuite])] = Seq(
    "alpha.test" -> Seq(withFastAndSlowSucceeding("Alpha1"), withFastAndSlowSucceeding("Alpha2")),
    "beta.test" -> Seq(withFastAndSlowSucceeding("Beta1"))
  )

  def addRun(consolidation: Consolidation, module: ModuleName, suites: Seq[SampleSuite]): Unit = {
    val clock = new TickingClock
    addRun(consolidation, module, suites, () => clock.now())
  }

  /** Adds the run of the suites, each event timed by `now` as it is written. */
  def addRun(consolidation: Consolidation, module: ModuleName, suites: Seq[SampleSuite], now: () => Instant): Unit =
    consolidation.addRun(module) { feed =>
      run(suites, now).foreach(line => feed.add(RunEvent.decode(line)))
      suites.flatMap(_.tests).flatMap(_.stdoutLines).foreach(line => feed.add(CapturedLine.Stdout(line)))
    }

  /** Runs each test of the suites, and gives the run's event log, its events timed 1, 2, 3 and on, in milliseconds. */
  def run(suites: Seq[SampleSuite]): Seq[String] = {
    val clock = new TickingClock
    run(suites, () => clock.now())
  }

  /** Runs each test of the suites, and gives the run's event log, each event timed by `now` as it is written. */
  def run(suites: Seq[SampleSuite], now: () => Instant): Seq[String] = {
    val runStarting = s""""event":"RunStarting","testCount":${suites.map(_.tests.size).sum},"configMap":{}"""
    val events = (runStarting +: suites.flatMap(_.run())) :+ """"event":"RunCompleted""""
    val structure = s"""{"item":"structure","nodes":[${suites.flatMap(_.structureNodes).mkString(",")}]}"""
    val timedEvents = events.map(event => s"""{"item":"event",$event,"threadName":"main","timeStamp":${now().toEpochMilli}}""")
    (EventLogs.runStarted +: structure +: timedEvents) :+ EventLogs.runEndedCompleted
  }
}
