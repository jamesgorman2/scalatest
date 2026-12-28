package org.scalatest.mill

import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder

/**
 * A suite whose every test succeeds.
 *
 * @param className the suite's class name, such as `samples.StackSuite`
 * @param tests     the name of each test
 */
private[mill] final class SucceedingSuite(className: String, tests: Seq[String]) {

  /** Add the events of a run of this suite alone, timed 1, 2, 3 and on, in milliseconds. */
  def addTo(run: RunResultStateBuilder): Unit = {
    val suite = new SuiteEventLog(className, tests)
    val testEvents = tests.flatMap(test => Seq[Long => String](suite.testStarting(test), suite.testSucceeded(test)))
    val events =
      Seq[Long => String](EventLogs.runStarting(tests.size), suite.suiteStarting) ++ testEvents ++
        Seq[Long => String](suite.suiteCompleted, EventLogs.runCompleted)
    val timedEvents = events.zipWithIndex.map((event, index) => event(index + 1L))
    val eventLog = (EventLogs.runStarted +: suite.structure +: timedEvents) :+ EventLogs.runEndedCompleted
    eventLog.foreach(line => run.add(RunEvent.decode(line)))
  }
}
