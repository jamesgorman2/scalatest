package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import scala.concurrent.duration.Duration

final class InMemoryWorkerEventLogSpec extends AnyFreeSpec with should.Matchers {

  private def readerFailureAfter(
      eventLog: InMemoryWorkerEventLog,
      addRun: () => RunResultStateBuilder,
      addEvent: (RunResultStateBuilder, RunEvent) => Unit = _.add(_)
  )(test: => Unit): Option[Throwable] = {
    @volatile var workerHasExited = false
    val reader = eventLog.newReader(addRun, hasExited = () => workerHasExited, addEvent)
    reader.start()
    try {
      test
    } finally {
      workerHasExited = true
    }
    reader.awaitEnd().failure
  }

  "The reader does not read or record any lines while it is paused, and records them afterwards" in {
    val consolidation = SelectedModulesConsolidation.start(Nil)
    val module = consolidation.module(ModuleName("core.test"))
    val eventLog = new InMemoryWorkerEventLog(new InMemoryBuildThreads)
    def suitesRecorded: Seq[String] =
      for {
        moduleState <- consolidation.state.modules
        run <- moduleState.runs
        suite <- run.suites
      } yield suite.name

    readerFailureAfter(eventLog, () => module.addRun(None)) {
      eventLog.write(EventLogs.runStarted)
      eventLog.withReaderPaused {
        eventLog.write(EventLogs.testClassStarting(TestClassName("core.LedgerSpec")))
        eventLog.open().readAvailable() shouldBe empty
      }
      suitesRecorded shouldBe Seq("core.LedgerSpec")
    } shouldBe None
  }

  "Writing an event to the event log of an in-memory test worker" - {
    "returns after the event is recorded and its failure is handled" in {
      val consolidation = SelectedModulesConsolidation.start(Nil)
      val module = consolidation.module(ModuleName("core.test"))
      val suite = new SuiteEventLog("core.LedgerSpec", Seq("balances"))
      val eventLog = new InMemoryWorkerEventLog(new InMemoryBuildThreads)
      @volatile var failureIsHandled = false
      def addEvent(run: RunResultStateBuilder, event: RunEvent): Unit = {
        run.add(event)
        if (event.canFailNode) failureIsHandled = true
      }

      readerFailureAfter(eventLog, () => module.addRun(None), addEvent) {
        eventLog.write(EventLogs.runStarted, suite.structure, suite.suiteStarting(1), suite.testStarting("balances")(2))
        consolidation.state.modules.flatMap(_.runs).flatMap(_.suites).map(_.failed) shouldBe Seq(false)
        eventLog.write(suite.testFailed("balances", "out by one")(3))
        failureIsHandled shouldBe true
      } shouldBe None
    }

    "returns, and so does each later write, if the reader ends because" - {
      "an event cannot be recorded" in {
        val module = SelectedModulesConsolidation.start(Nil).module(ModuleName("core.test"))
        val eventLog = new InMemoryWorkerEventLog(new InMemoryBuildThreads)

        readerFailureAfter(eventLog, () => module.addRun(None)) {
          eventLog.write(EventLogs.runStarted, EventLogs.undecodableLine)
          eventLog.write(EventLogs.runEndedCompleted)
        } should not be empty
      }

      "the run cannot be added" in {
        val eventLog = new InMemoryWorkerEventLog(new InMemoryBuildThreads)
        val thrown = new IllegalStateException("the module has ended")

        readerFailureAfter(eventLog, () => throw thrown) {
          eventLog.write(EventLogs.runStarted)
          eventLog.write(EventLogs.runEndedCompleted)
        } shouldBe Some(thrown)
      }
    }

    "throws an error that names the log if nothing reads it within the time limit" in {
      val eventLog = new InMemoryWorkerEventLog(new InMemoryBuildThreads(timeLimit = Duration.Zero))

      the[IllegalStateException] thrownBy eventLog.write(EventLogs.runStarted) should have message
        s"the in-memory build did not become idle: still waiting for the reader of ${ eventLog.name }"
    }
  }
}
