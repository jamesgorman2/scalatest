package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import scala.concurrent.duration.Duration

final class SteppedEventLogSpec extends AnyFreeSpec with should.Matchers {

  private def failureOfReading(
      eventLog: SteppedEventLog,
      addRun: () => RunResultStateBuilder,
      addEvent: (RunResultStateBuilder, RunEvent) => Unit = _.add(_)
  )(test: => Unit): Option[Throwable] = {
    @volatile var workerHasExited = false
    val reader = eventLog.reader(addRun, hasExited = () => workerHasExited, addEvent)
    reader.start()
    try {
      test
    } finally {
      workerHasExited = true
    }
    reader.awaitEnd().failure
  }

  "Lines that are held back can be read, and are recorded, only once the function that writes them has returned" in {
    val consolidation = SelectedModulesConsolidation.start(Nil)
    val module = consolidation.module(ModuleName("core.test"))
    val eventLog = new SteppedEventLog(new SteppedThreads)
    def classesNotRun: Seq[TestClassName] = consolidation.state.modules.flatMap(_.runs).flatMap(_.testClassesNotRun)

    failureOfReading(eventLog, () => module.addRun(None)) {
      eventLog.write(EventLogs.runStarted)
      eventLog.heldBackDuring {
        eventLog.write(EventLogs.testClassNotRun("core.LedgerSpec"))
        eventLog.open().readAvailable() shouldBe empty
      }
      classesNotRun shouldBe Seq(TestClassName("core.LedgerSpec"))
    } shouldBe None
  }

  "Writing an event to a stepped event log" - {
    "returns once the event is recorded and what follows from its failure is over" in {
      val consolidation = SelectedModulesConsolidation.start(Nil)
      val module = consolidation.module(ModuleName("core.test"))
      val suite = new SuiteEventLog("core.LedgerSpec", Seq("balances"))
      val eventLog = new SteppedEventLog(new SteppedThreads)
      @volatile var failureHandled = false
      def addEvent(run: RunResultStateBuilder, event: RunEvent): Unit = {
        run.add(event)
        if (event.canFailANode) failureHandled = true
      }

      failureOfReading(eventLog, () => module.addRun(None), addEvent) {
        eventLog.write(EventLogs.runStarted, suite.structure, suite.suiteStarting(1), suite.testStarting("balances")(2))
        consolidation.state.modules.flatMap(_.runs).flatMap(_.suites).map(_.failed) shouldBe Seq(false)
        eventLog.write(suite.testFailed("balances", "out by one")(3))
        failureHandled shouldBe true
      } shouldBe None
    }

    "returns, as each later write does, where the reader ends because" - {
      "an event cannot be recorded" in {
        val module = SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test"))
        val eventLog = new SteppedEventLog(new SteppedThreads)

        failureOfReading(eventLog, () => module.addRun(None)) {
          eventLog.write(EventLogs.runStarted, EventLogs.undecodableLine)
          eventLog.write(EventLogs.runEndedCompleted)
        } should not be empty
      }

      "the run cannot be added" in {
        val eventLog = new SteppedEventLog(new SteppedThreads)
        val thrown = new IllegalStateException("the module has ended")

        failureOfReading(eventLog, () => throw thrown) {
          eventLog.write(EventLogs.runStarted)
          eventLog.write(EventLogs.runEndedCompleted)
        } shouldBe Some(thrown)
      }
    }

    "names the log where nothing reads it within the time limit" in {
      val eventLog = new SteppedEventLog(new SteppedThreads(timeLimit = Duration.Zero))

      the[IllegalStateException] thrownBy eventLog.write(EventLogs.runStarted) should have message
        s"the in-memory build did not come to rest: still waiting for the reader of ${ eventLog.name }"
    }
  }
}
