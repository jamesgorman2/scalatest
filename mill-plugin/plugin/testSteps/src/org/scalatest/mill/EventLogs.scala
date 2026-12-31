package org.scalatest.mill

import org.scalatest.events.TestClassName

private[mill] object EventLogs {

  val runStarted: String = runStartedBy(pid = 4242, startTime = "2026-11-14T01:02:03.456Z")
  val runEndedCompleted: String = """{"item":"runEnded","outcome":"completed"}"""
  val runEndedStopped: String = """{"item":"runEnded","outcome":"stopped"}"""

  val haltedOnFailure: String = """{"item":"haltedOnFailure"}"""

  val completedRun: String = s"$runStarted\n$runEndedCompleted\n"

  val undecodableLine: String = "not an event"

  val runWithUndecodableLine: String = s"$runStarted\n$undecodableLine\n$runEndedCompleted\n"

  val completedRunThenUndecodableLine: String = s"$completedRun$undecodableLine\n"

  def runStartedBy(pid: Long, startTime: String): String = s"""{"item":"runStarted","pid":$pid,"startTime":"$startTime"}"""

  def testClassStarting(testClass: TestClassName): String = s"""{"item":"testClassStarting","className":"${ testClass.value }"}"""

  def testClassNotRun(className: String): String = s"""{"item":"testClassNotRun","className":"$className"}"""

  def runStarting(testCount: Int)(timeStamp: Long): String =
    event(s""""event":"RunStarting","testCount":$testCount,"configMap":{}""", timeStamp)

  def runCompleted(timeStamp: Long): String = event(""""event":"RunCompleted"""", timeStamp)

  def runAborted(message: String)(timeStamp: Long): String = event(s""""event":"RunAborted","message":"$message"""", timeStamp)

  /** The event has no node, because the suite is not in the run's test structure. */
  def suiteAbortedWithoutNode(message: String)(timeStamp: Long): String = event(s""""event":"SuiteAborted","message":"$message"""", timeStamp)

  def runStopped(timeStamp: Long): String = event(""""event":"RunStopped"""", timeStamp)

  /** @param fields the JSON fields of the event, without those that every event has */
  def event(fields: String, timeStamp: Long): String = s"""{"item":"event",$fields,"threadName":"main","timeStamp":$timeStamp}"""
}
