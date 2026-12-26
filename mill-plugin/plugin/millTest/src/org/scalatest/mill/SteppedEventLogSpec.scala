package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.eventlog.EventLogReader
import org.scalatest.wordspec.AnyWordSpec
import scala.concurrent.duration.DurationInt

final class SteppedEventLogSpec extends AnyWordSpec with should.Matchers {

  "Writing an event to a stepped event log" should {
    "return once the event is recorded, and all that its recording calls is over" in {
      val consolidation = SelectedModulesConsolidation.start(Nil)
      val module = consolidation.module(ModuleName("core.test"))
      val suite = new SuiteEventLog("core.LedgerSpec", Seq("balances"))
      val eventLog = new SteppedEventLog(new SteppedThreads)
      @volatile var failureHandled = false
      @volatile var workerHasExited = false
      consolidation.onFailure(() => failureHandled = true)
      val reader = new EventLogReader(eventLog, () => module.addRun(None), hasExited = _ => workerHasExited, pollInterval = 1.millis)
      reader.start()

      eventLog.write(EventLogs.runStarted, suite.structure, suite.suiteStarting(1), suite.testStarting("balances")(2))
      consolidation.state.modules.flatMap(_.runs).flatMap(_.suites).map(_.failed) shouldBe Seq(false)
      eventLog.write(suite.testFailed("balances", "out by one")(3))
      failureHandled shouldBe true

      workerHasExited = true
      reader.awaitEnd()
    }
  }
}
