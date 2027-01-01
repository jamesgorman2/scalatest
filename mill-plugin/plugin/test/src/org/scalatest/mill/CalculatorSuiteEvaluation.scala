package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.TestClassName

/** The consolidation of an evaluation whose one test class, `CalculatorSuite`, the test runs one step at a time. */
private[mill] final class CalculatorSuiteEvaluation(testCount: Int) {

  private val testClass: TestClassName = TestClassName("samples.CalculatorSuite")

  private val tests: Seq[String] = (1 to testCount).map(number => s"test $number")

  private val eventLog: SuiteEventLog = new SuiteEventLog(testClass.value, tests)

  private var suiteHasStarted: Boolean = false

  private var waitingTests: Seq[String] = tests

  val consolidation: ConsolidatedTestResultStateBuilder = SelectedModulesConsolidation.start(Nil)

  private val module = consolidation.module(ModuleName("core.test"))

  private lazy val run: RunResultStateBuilder = module.addRun(Some(Workers.workerOf(0)))

  def addTestClasses(): Unit = module.addTestClasses(Seq(testClass))

  def startSuite(): Unit = {
    suiteHasStarted = true
    add(eventLog.structure, eventLog.suiteStarting(timeStamp = 0))
  }

  def succeedNextTest(): Unit = endNextTest(eventLog.testSucceeded(_)(timeStamp = 0))

  def failNextTest(): Unit = endNextTest(eventLog.testFailed(_, "2 did not equal 3")(timeStamp = 0))

  /** Runs everything that is left. Every test that runs succeeds. */
  def end(): ConsolidatedTestResultState = {
    if (!suiteHasStarted) startSuite()
    while (waitingTests.nonEmpty) succeedNextTest()
    add(eventLog.suiteCompleted(timeStamp = 0))
    run.end()
    module.end()
    consolidation.end()
    consolidation.state
  }

  private def endNextTest(endOf: String => String): Unit = {
    val test = waitingTests.head
    waitingTests = waitingTests.tail
    add(eventLog.testStarting(test)(timeStamp = 0), endOf(test))
  }

  private def add(lines: String*): Unit = lines.foreach(line => run.add(RunEvent.decode(line)))
}
