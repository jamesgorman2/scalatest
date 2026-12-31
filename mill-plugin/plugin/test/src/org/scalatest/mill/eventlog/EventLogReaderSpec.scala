package org.scalatest.mill.eventlog

import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.scalatest.concurrent.Signaler
import org.scalatest.concurrent.ThreadSignaler
import org.scalatest.concurrent.TimeLimits
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunProcess
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.events.MalformedTestEventLogException
import org.scalatest.matchers.should
import org.scalatest.mill.ConsolidationUnderTest
import org.scalatest.mill.EventLogs.*
import org.scalatest.mill.InMemoryEventLogFile
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class EventLogReaderSpec extends AnyWordSpec with should.Matchers with TimeLimits {

  private val watchTimeout: FiniteDuration = 30.seconds

  private implicit val signaler: Signaler = ThreadSignaler

  private final class ReaderFixture(eventLogFile: EventLogFile) {
    private val consolidationUnderTest = new ConsolidationUnderTest
    private val module = consolidationUnderTest.module(ModuleName("core.test"))
    val processExited: AtomicBoolean = new AtomicBoolean(false)
    val exitedOnceWorkerHasEnded: AtomicBoolean = new AtomicBoolean(false)
    val processesWatched: mutable.Set[RunProcess] = mutable.Set.empty[RunProcess]
    private val firstWatch: CountDownLatch = new CountDownLatch(1)
    private val secondWatch: CountDownLatch = new CountDownLatch(2)

    val reader: EventLogReader = new EventLogReader(eventLogFile, () => module.addRun(None), addEvent = _.add(_), watch, 1.millis)

    private def watch(process: RunProcess, workerHasEnded: Boolean): Boolean = {
      processesWatched.synchronized(processesWatched += process)
      firstWatch.countDown()
      secondWatch.countDown()
      processExited.get || (exitedOnceWorkerHasEnded.get && workerHasEnded)
    }

    def awaitFirstWatch(): Unit =
      if (!firstWatch.await(watchTimeout.toMillis, TimeUnit.MILLISECONDS)) fail("the reader never watched the run's process")

    /** The reader watches a second time only if the first watch did not end its reading. */
    def awaitSecondWatch(): Unit =
      if (!secondWatch.await(watchTimeout.toMillis, TimeUnit.MILLISECONDS)) fail("the reader did not watch the run's process a second time")

    def runsAdded: Int = consolidationUnderTest.consolidation.state.modules.map(_.runs.size).sum

    def outputWithoutSummaryLine: Seq[String] = consolidationUnderTest.outputWithoutSummaryLine

    def awaitEnd(): EventLogReader.Reading = failAfter(5.seconds)(reader.awaitEnd())

    /** The state once the worker and the reader have ended, and the run, if any, and the consolidation have been ended. */
    def stateAfterEnd(): ConsolidatedTestResultState = {
      reader.workerEnded()
      val reading = awaitEnd()
      reading.run.foreach(_.end())
      reading.failure.foreach(throwable => throw throwable)
      endConsolidation()
    }

    def endConsolidation(): ConsolidatedTestResultState = consolidationUnderTest.end()
  }

  "An event log reader" when {
    "its worker ends with no event log file" should {
      "add no run, and leave the consolidation unfailed" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile())
        fixture.reader.start()
        fixture.stateAfterEnd().failed shouldBe false
        fixture.runsAdded shouldBe 0
      }
    }

    "the event log holds a run that completes, and its process has exited" should {
      "add the run, with its every event" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.processExited.set(true)
        fixture.reader.start()
        fixture.stateAfterEnd().failed shouldBe false
        fixture.runsAdded shouldBe 1
        fixture.outputWithoutSummaryLine shouldBe Seq("[core.test]")
      }
    }

    "the event log file cannot be opened at first" should {
      "keep trying to open it, then read the run" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.openingAfterFailures(3, holding = completedRun))
        fixture.processExited.set(true)
        fixture.reader.start()
        fixture.stateAfterEnd().failed shouldBe false
        fixture.runsAdded shouldBe 1
      }
    }

    "the event log file never opens" should {
      "give what opening it threw" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.neverOpening(holding = completedRun))
        fixture.processExited.set(true)
        fixture.reader.start()
        a[FileNotFoundException] should be thrownBy fixture.stateAfterEnd()
      }
    }

    "the run's process is still running" should {
      "keep reading events the run appends until the process exits" in {
        val file = InMemoryEventLogFile()
        file.append(s"$runStarted\n")
        val fixture = new ReaderFixture(file)
        fixture.reader.start()
        fixture.awaitFirstWatch()
        file.append(s"$runEndedCompleted\n")
        fixture.processExited.set(true)
        fixture.stateAfterEnd().failed shouldBe false
      }
    }

    "the run's process counts as exited only once its worker has ended" should {
      "keep reading events the run appends until the worker ends" in {
        val file = InMemoryEventLogFile.holding(s"$runStarted\n")
        val fixture = new ReaderFixture(file)
        fixture.exitedOnceWorkerHasEnded.set(true)
        fixture.reader.start()
        fixture.awaitSecondWatch()
        file.append(s"$runEndedCompleted\n")
        fixture.stateAfterEnd().failed shouldBe false
      }
    }

    "the event log holds a runStarted event" should {
      "watch the process the event names" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.processExited.set(true)
        fixture.reader.start()
        fixture.stateAfterEnd()
        fixture.processesWatched.map(_.pid.value) shouldBe Set(4242L)
        fixture.processesWatched.map(_.startTime.toString) shouldBe Set("2026-11-14T01:02:03.456Z")
      }
    }

    "the run's process exits without the run's runEnded event" should {
      "add the run without an ending, so that the run does not finish" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(s"$runStarted\n"))
        fixture.processExited.set(true)
        fixture.reader.start()
        fixture.stateAfterEnd().failed shouldBe true
      }
    }

    "the event log's last line is torn" should {
      "add no event for it" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(s"$runStarted\n${runEndedCompleted.take(20)}"))
        fixture.processExited.set(true)
        fixture.reader.start()
        fixture.stateAfterEnd().failed shouldBe true
      }
    }

    "a line cannot be decoded" should {
      "give what reading threw, naming the line and why it cannot be decoded" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(runWithUndecodableLine))
        fixture.reader.start()
        val thrown = intercept[MalformedTestEventLogException](fixture.stateAfterEnd())
        thrown.line shouldBe undecodableLine
        thrown.reason should not be empty
      }
      "stop reading there, though the process still runs" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(runWithUndecodableLine))
        fixture.reader.start()
        intercept[MalformedTestEventLogException](fixture.stateAfterEnd())
        fixture.endConsolidation().failed shouldBe true
      }
    }

    "reading the run fails" should {
      "give the run alongside what reading threw" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(runWithUndecodableLine))
        fixture.reader.start()
        val reading = fixture.awaitEnd()
        reading.run shouldBe defined
        reading.failure shouldBe defined
      }
    }

    "opening the event log file throws a fatal error" should {
      def readingOnceOpeningThrew(): EventLogReader.Reading = {
        val file = InMemoryEventLogFile.holding(completedRun)
        file.throwOnOpen(new LinkageError("a class cannot be loaded"))
        val fixture = new ReaderFixture(file)
        fixture.reader.start()
        fixture.awaitEnd()
      }

      "give what opening it threw" in {
        readingOnceOpeningThrew().failure.map(_.toString) shouldBe Some("java.lang.LinkageError: a class cannot be loaded")
      }

      "give the run that it added, so that the run can be ended" in {
        readingOnceOpeningThrew().run shouldBe defined
      }
    }

    "adding the run throws" should {
      "give what adding it threw, with no run" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.endConsolidation()
        fixture.reader.start()
        val reading = fixture.awaitEnd()
        reading.run shouldBe None
        reading.failure.map(_.getMessage) shouldBe Some("the consolidation has ended")
      }
    }

    "it was never started" should {
      "give no run once awaited, at once" in {
        val fixture = new ReaderFixture(InMemoryEventLogFile.holding(completedRun))
        fixture.awaitEnd() shouldBe EventLogReader.Reading.nothing
      }
    }
  }
}
