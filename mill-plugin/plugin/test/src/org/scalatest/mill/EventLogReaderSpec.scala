package org.scalatest.mill

import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.scalatest.concurrent.Signaler
import org.scalatest.concurrent.ThreadSignaler
import org.scalatest.concurrent.TimeLimits
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunProcess
import org.scalatest.events.MalformedTestEventLogException
import org.scalatest.matchers.should
import org.scalatest.mill.EventLogs.*
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

final class EventLogReaderSpec extends AnyWordSpec with should.Matchers with TimeLimits {

  private val firstWatchTimeout: FiniteDuration = 30.seconds

  private final class EventLogFileThatThrowsOnOpen(thrown: Throwable) extends EventLogFile {
    val name: String = "event log file that throws on open"
    def exists: Boolean = true
    def open(): EventLogInput = throw thrown
  }

  private final class Reading(eventLogFile: EventLogFile) {
    private val consolidationUnderTest = new ConsolidationUnderTest
    val consolidation: Consolidation = consolidationUnderTest.consolidation
    val counting: CountingConsolidation = new CountingConsolidation(consolidation, ModuleName("core.test"))
    val processExited: AtomicBoolean = new AtomicBoolean(false)
    val processesWatched: mutable.Set[RunProcess] = mutable.Set.empty[RunProcess]
    private val firstWatch: CountDownLatch = new CountDownLatch(1)

    val reader: EventLogReader = new EventLogReader(eventLogFile, counting.addRun, () => counting.addProcessEndedBeforeAnyRun(), watch, 1.millis)

    private def watch(process: RunProcess): Boolean = {
      processesWatched.synchronized(processesWatched += process)
      firstWatch.countDown()
      processExited.get
    }

    def awaitFirstWatch(): Unit =
      if (!firstWatch.await(firstWatchTimeout.toMillis, TimeUnit.MILLISECONDS)) fail("the reader never watched the run's process")

    def outputWithoutSummaryLine: Seq[String] = consolidationUnderTest.outputWithoutSummaryLine

    def stateAfterEnd(workerProcess: WorkerProcess = WorkerProcess.EndedWithResult): ConsolidationState =
      stateAfter(reader.workerHasEnded(workerProcess))

    def stateAfterUnknownEnd(): ConsolidationState = stateAfter(reader.workerEndIsUnknown())

    private def stateAfter(workerEnd: => Unit): ConsolidationState = {
      workerEnd
      reader.awaitStreamEnd().failure.foreach(throwable => throw throwable)
      consolidationUnderTest.end()
    }
  }

  "An event log reader" when {
    Seq(
      "wrote its result" -> WorkerProcess.EndedWithResult,
      "ended without writing its result" -> WorkerProcess.EndedWithoutResult
    ).foreach { case (howTheProcessEnded, process) =>
      s"its worker started a process that $howTheProcessEnded, and it ends with no event log file" should {
        "add no run, but add the worker's process as one that ended before any run existed in it" in {
          val reading = new Reading(InMemoryEventLogFile())
          reading.reader.start()
          reading.stateAfterEnd(process) shouldBe ConsolidationState.EndedFailed
          reading.counting.runsAdded shouldBe 0
          reading.counting.processesEndedBeforeAnyRun shouldBe 1
        }
      }
    }

    "its worker started no process and ends with no event log file" should {
      "add neither a run nor a process, and leave the consolidation unfailed" in {
        val reading = new Reading(InMemoryEventLogFile())
        reading.reader.start()
        reading.stateAfterEnd(WorkerProcess.NotStarted) shouldBe ConsolidationState.Ended
        reading.counting.runsAdded shouldBe 0
        reading.counting.processesEndedBeforeAnyRun shouldBe 0
      }
    }

    "its worker's end is unknown and it ends with no event log file" should {
      "add neither a run nor a process, and leave the consolidation unfailed" in {
        val reading = new Reading(InMemoryEventLogFile())
        reading.reader.start()
        reading.stateAfterUnknownEnd() shouldBe ConsolidationState.Ended
        reading.counting.runsAdded shouldBe 0
        reading.counting.processesEndedBeforeAnyRun shouldBe 0
      }
    }

    "the event log holds a run that completes, and its process has exited" should {
      "add the run, with its every event, and end its event stream" in {
        val reading = new Reading(InMemoryEventLogFile.holding(completedRun))
        reading.processExited.set(true)
        reading.reader.start()
        reading.stateAfterEnd() shouldBe ConsolidationState.Ended
        reading.counting.runsAdded shouldBe 1
        reading.counting.processesEndedBeforeAnyRun shouldBe 0
        reading.outputWithoutSummaryLine shouldBe Seq("[core.test]")
      }
    }

    "the event log file cannot be opened at first" should {
      "keep trying to open it, then read the run" in {
        val reading = new Reading(InMemoryEventLogFile.openingAfterFailures(3, holding = completedRun))
        reading.processExited.set(true)
        reading.reader.start()
        reading.stateAfterEnd() shouldBe ConsolidationState.Ended
        reading.counting.runsAdded shouldBe 1
      }
    }

    "the event log file never opens" should {
      "give what opening it threw" in {
        val reading = new Reading(InMemoryEventLogFile.neverOpening(holding = completedRun))
        reading.processExited.set(true)
        reading.reader.start()
        a[FileNotFoundException] should be thrownBy reading.stateAfterEnd()
      }
    }

    "the run's process is still running" should {
      "keep reading events the run appends until the process exits" in {
        val file = InMemoryEventLogFile()
        file.append(s"$runStarted\n")
        val reading = new Reading(file)
        reading.reader.start()
        reading.awaitFirstWatch()
        file.append(s"$runEndedCompleted\n")
        reading.processExited.set(true)
        reading.stateAfterEnd() shouldBe ConsolidationState.Ended
      }
    }

    "the event log holds a runStarted event" should {
      "watch the process the event names" in {
        val reading = new Reading(InMemoryEventLogFile.holding(completedRun))
        reading.processExited.set(true)
        reading.reader.start()
        reading.stateAfterEnd()
        reading.processesWatched.map(_.pid.value) shouldBe Set(4242L)
        reading.processesWatched.map(_.startTime.toString) shouldBe Set("2026-11-14T01:02:03.456Z")
      }
    }

    "the run's process exits without the run's runEnded event" should {
      "end the run's event stream, so that the run does not finish" in {
        val reading = new Reading(InMemoryEventLogFile.holding(s"$runStarted\n"))
        reading.processExited.set(true)
        reading.reader.start()
        reading.stateAfterEnd() shouldBe ConsolidationState.EndedFailed
      }
    }

    "the event log's last line is torn" should {
      "add no event for it" in {
        val reading = new Reading(InMemoryEventLogFile.holding(s"$runStarted\n${runEndedCompleted.take(20)}"))
        reading.processExited.set(true)
        reading.reader.start()
        reading.stateAfterEnd() shouldBe ConsolidationState.EndedFailed
      }
    }

    "a line cannot be decoded" should {
      "give what reading threw, naming the line and why it cannot be decoded" in {
        val reading = new Reading(InMemoryEventLogFile.holding(runWithUndecodableLine))
        reading.reader.start()
        val thrown = intercept[MalformedTestEventLogException](reading.stateAfterEnd())
        thrown.line shouldBe undecodableLine
        thrown.reason should not be empty
      }
      "end the run's event stream there, though the process still runs" in {
        val reading = new Reading(InMemoryEventLogFile.holding(runWithUndecodableLine))
        reading.reader.start()
        intercept[MalformedTestEventLogException](reading.stateAfterEnd())
        reading.consolidation.end()
        reading.consolidation.state shouldBe ConsolidationState.EndedFailed
      }
    }

    "reading the run fails" should {
      "give the run alongside what reading threw" in {
        val reading = new Reading(InMemoryEventLogFile.holding(runWithUndecodableLine))
        reading.reader.start()
        val streamEnd = reading.reader.awaitStreamEnd()
        streamEnd.addedRun shouldBe defined
        streamEnd.failure shouldBe defined
      }
    }

    "opening the event log file throws a fatal error" should {
      "rethrow it once awaited" in {
        val reading = new Reading(new EventLogFileThatThrowsOnOpen(new LinkageError("a class cannot be loaded")))
        reading.reader.start()
        intercept[LinkageError](reading.reader.awaitStreamEnd()).getMessage shouldBe "a class cannot be loaded"
      }
    }

    "adding the run throws" should {
      "give what adding it threw, with no run" in {
        val reading = new Reading(InMemoryEventLogFile.holding(completedRun))
        reading.consolidation.end()
        reading.reader.start()
        val streamEnd = reading.reader.awaitStreamEnd()
        streamEnd.addedRun shouldBe None
        streamEnd.failure.map(_.getMessage) shouldBe Some("the consolidation has ended")
      }
    }

    "it was never started" should {
      "give no run once awaited, at once" in {
        val reading = new Reading(InMemoryEventLogFile.holding(completedRun))
        implicit val signaler: Signaler = ThreadSignaler
        failAfter(firstWatchTimeout)(reading.reader.awaitStreamEnd()) shouldBe EventLogReader.StreamEnd.nothingAdded
      }
    }
  }
}
