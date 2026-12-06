package org.scalatest.mill

import java.util.concurrent.atomic.AtomicInteger
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.EndedRun
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.RunFeed

private[mill] object EventLogs {

  val runStarted: String = """{"item":"runStarted","pid":4242,"startTime":"2026-11-14T01:02:03.456Z"}"""
  val runEndedCompleted: String = """{"item":"runEnded","outcome":"completed"}"""

  val completedRun: String = s"$runStarted\n$runEndedCompleted\n"

  val undecodableLine: String = "not an event"

  val runWithUndecodableLine: String = s"$runStarted\n$undecodableLine\n$runEndedCompleted\n"

  val completedRunThenUndecodableLine: String = s"$completedRun$undecodableLine\n"

  def addRunReading(consolidation: Consolidation, module: ModuleName, eventLog: Seq[String]): Unit =
    consolidation.addRun(module)(feed => eventLog.foreach(line => feed.add(RunEvent.decode(line))))

  final class CountingConsolidation(consolidation: Consolidation, module: ModuleName) {

    private val runCount: AtomicInteger = new AtomicInteger(0)
    private val processEndedBeforeAnyRunCount: AtomicInteger = new AtomicInteger(0)

    def runsAdded: Int = runCount.get

    def processesEndedBeforeAnyRun: Int = processEndedBeforeAnyRunCount.get

    def addRun(readRun: RunFeed => Unit): EndedRun = {
      runCount.incrementAndGet()
      consolidation.addRun(module)(readRun)
    }

    def addProcessEndedBeforeAnyRun(): Unit = {
      processEndedBeforeAnyRunCount.incrementAndGet()
      consolidation.addProcessEndedBeforeAnyRun(module)
    }
  }
}
