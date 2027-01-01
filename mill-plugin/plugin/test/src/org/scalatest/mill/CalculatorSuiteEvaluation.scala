package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.TestClassName

/** Builds the consolidation of an evaluation with one test class, `CalculatorSuite`, one step at a time. */
private[mill] final class CalculatorSuiteEvaluation(testCount: Int) {

  private val testClass: TestClassName = TestClassName("samples.CalculatorSuite")

  private val tests: Seq[String] = (1 to testCount).map(number => s"test $number")

  private val eventLog: SuiteEventLog = new SuiteEventLog(testClass.value, tests)

  private var suiteHasStarted: Boolean = false

  private var waitingTests: Seq[String] = tests

  private var workerHasDied: Boolean = false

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

  /** Ends the run without running what is left of it. */
  def killWorker(): Unit = {
    workerHasDied = true
    run.workerEnded(result = None)
    run.end()
  }

  /** Runs everything that is left, unless the worker has died. Every test that runs succeeds. */
  def end(): ConsolidatedTestResultState = {
    if (!workerHasDied) completeRun()
    module.end()
    consolidation.end()
    consolidation.state
  }

  private def completeRun(): Unit = {
    if (!suiteHasStarted) startSuite()
    while (waitingTests.nonEmpty) succeedNextTest()
    add(eventLog.suiteCompleted(timeStamp = 0), EventLogs.runEndedCompleted)
    run.end()
  }

  private def endNextTest(endOf: String => String): Unit = {
    val test = waitingTests.head
    waitingTests = waitingTests.tail
    add(eventLog.testStarting(test)(timeStamp = 0), endOf(test))
  }

  private def add(lines: String*): Unit = lines.foreach(line => run.add(RunEvent.decode(line)))
}
