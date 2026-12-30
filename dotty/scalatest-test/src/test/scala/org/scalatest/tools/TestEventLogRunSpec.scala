package org.scalatest.tools

import java.io.FileNotFoundException
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.scalatest.DoNotDiscover
import org.scalatest.GivenWhenThen
import org.scalatest.StopOnFailure
import org.scalatest.Suite
import org.scalatest.WrapWith
import org.scalatest.events.EventLogComparison
import org.scalatest.events.NodePlace
import org.scalatest.events.Ordinal
import org.scalatest.events.RunStopped
import org.scalatest.events.SuiteId
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

final class TestEventLogRunSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with Matchers with TestEventLogRuns {

  import TestEventLogRunSpec.*

  private final case class EndedRun(suiteClassName: String, description: String, launch: Launch, ended: String)

  private final case class EarlyAbortedRun(description: String, arguments: List[String], readRunAgainFile: String => List[Memento])

  private val runsThatEnd = List(
    EndedRun("samples.SqrtPropSpec", "a suite whose one property succeeds", Launch.ByRunner, "completed"),
    EndedRun(
      "org.scalatest.samples.StopSuite",
      "a suite mixing in StopOnFailure whose first test fails",
      Launch.ByRunner,
      "stopped"
    ),
    EndedRun(
      "org.scalatest.samples.StopSuite",
      "a suite mixing in StopOnFailure whose first test fails",
      Launch.ByFramework,
      "stopped"
    )
  )

  // A launcher given an in-memory event log never opens the file the runner argument names.
  private val eventLogFileLeftUnopened = Paths.get("events.log")

  // A start that reached the file system would fail there with NoSuchFileException.
  private val eventLogFileInMissingFolder = Paths.get("a folder that does not exist", "events.log")

  private val noProcessHandle = new IllegalStateException("this JVM has no java.lang.ProcessHandle")

  // The process identity is passed by name, so the throw is delayed until the start reads it.
  private val startWithoutProcessHandle: Option[String] => Option[TestEventLogEmitter] =
    eventLogFile => TestEventLogEmitter.startedIfGiven(eventLogFile, throw noProcessHandle)

  private def assignedToTheRun(events: Vector[TestEventLogEvent]): Vector[TestEventLogEvent] =
    events.filter {
      case TestEventLogEvent.ScalaTestEvent(execution, _) => execution.isEmpty
      case _: TestEventLogEvent.Structure | _: TestEventLogEvent.TestClassStarting => false
      case TestEventLogEvent.HaltedOnFailure | _: TestEventLogEvent.TestClassNotRun => true
      case _: TestEventLogEvent.RunStarted | _: TestEventLogEvent.RunEnded => true
    }

  private final class RunUnderWay {

    private val inMemory = new InMemoryEventLogToStart(eventLogFileLeftUnopened)
    private val runner = frameworkRunnerStartingEventLogWith(runnerArgument(eventLogFileLeftUnopened), inMemory.start)

    def eventLog: Vector[TestEventLogEvent] = decoded(inMemory.lines)

    def isGiven(testClass: Class[? <: Suite], explicitlySpecified: Boolean = true): Unit =
      isGivenClassNamed(testClass.getName, explicitlySpecified)

    def isGivenClassNamed(className: String, explicitlySpecified: Boolean = true): Unit =
      execute(runner, className, explicitlySpecified, _ => (), new RecordingLogger)

    def end(): Unit = {
      runner.done()
      ()
    }
  }

  // As a Mill worker runs a task: Framework throws a StackOverflowError again after it has reported that the suite aborted.
  private def runCatchingWhatItThrows(task: => Unit): Unit =
    try task catch { case _: Throwable => () }

  private def testsOfInvoiceSuiteThatSucceeded(eventLog: Vector[TestEventLogEvent]): Vector[TestName] = {
    val invoiceSuite = NodePlace.Suite(SuiteId(classOf[InvoiceSuite].getName), 0)
    eventLog.collect { case TestEventLogEvent.ScalaTestEvent(Some(execution), _: TestEvent.TestSucceeded) => execution.node.places }
      .collect { case Vector(`invoiceSuite`, NodePlace.Test(testName)) => testName }
  }

  private final case class NotStartedOnInvoiceSuite(
    state: String,
    classesGivenBefore: Seq[Class[? <: Suite]],
    invoiceSuiteIsExplicitlySpecified: Boolean
  )

  private val statesInWhichARunDoesNotStartOnInvoiceSuite = Seq(
    NotStartedOnInvoiceSuite("`LedgerSuite` has stopped the run", Seq(classOf[StoppingLedgerSuite]), invoiceSuiteIsExplicitlySpecified = true),
    NotStartedOnInvoiceSuite("`InvoiceSuite` has the annotation `@DoNotDiscover`", Nil, invoiceSuiteIsExplicitlySpecified = false)
  )

  private final case class RejectedClass(description: String, className: String)

  private val classesThatARunRejects = Seq(
    RejectedClass("a class that does not exist", "samples.NoSuchSuite"),
    RejectedClass("a suite that has neither a public no-argument constructor nor `@WrapWith`", classOf[SuiteOfNamedLedger].getName)
  )

  private def startOn(testClass: Class[? <: Suite]): TestEventLogEvent = TestEventLogEvent.TestClassStarting(TestClassName(testClass.getName))

  private def readerFindingNoFileNamed(missingFileName: String): String => List[Memento] = fileName => {
    if (fileName == missingFileName) throw new FileNotFoundException(s"$fileName (No such file or directory)")
    else noRunAgainFileToRead(fileName)
  }

  Feature("The run in its test event log") {

    Scenario("A build tool's runner writes the run's start when it is constructed", OutOfProcessTestTag) {
      val process = ProcessHandle.current()
      val startTime = process.info().startInstant()
      assume(startTime.isPresent, "this process has no start time")
      val pid = process.pid()
      val startTimeText = startTime.get.toString
      TemporaryEventLog.in { eventLogFile =>
        When("a build tool's runner is constructed with the runner argument")
        val runner = frameworkRunner(runnerArgument(eventLogFile))
        try {
          val lines = TemporaryEventLog.lines(eventLogFile)

          Then("before it is given a task, the event log's first event is the run's start")
          And("that event's PID and process start time are those ProcessHandle.current() gives in the run's process")
          lines.head shouldBe TestEventLogLine.runStarted(pid, startTimeText)
          val events = decoded(lines)
          events.head shouldBe TestEventLogEvent.RunStarted(pid, startTimeText)
          EventLogComparison.mismatchWhenIs(events.take(1), built("run started")) shouldBe None

          And("the event log holds no structure")
          lines.filter(_.contains(""""item":"structure"""")) shouldBe Vector.empty
          events.collect { case structure: TestEventLogEvent.Structure => structure } shouldBe Vector.empty
        } finally {
          runner.done()
        }
      }
    }

    runsThatEnd.foreach { run =>
      Scenario(s"A run of ${run.description}, launched by ${run.launch.named}, ends ${run.ended}") {
        Given(run.description)
        When(s"${run.launch.named} runs it with the runner argument")
        val lines = driverOf(run.launch, run.suiteClassName).eventLogWithTheArgument()

        Then(s"the event log's last event is that the run ended ${run.ended}")
        lines.last shouldBe TestEventLogLine.runEnded(run.ended)
        EventLogComparison.mismatchWhenIs(decoded(lines).takeRight(1), built(s"run ended ${run.ended}")) shouldBe None
      }
    }

    Scenario("The events of a build tool's run that fall outside every suite are assigned to the run") {
      Given("a suite whose one property succeeds")
      When("a build tool runs it with the runner argument")
      val lines = eventLogLinesOf(runByScalaTestRunner(List("samples.SqrtPropSpec"), withEventLog = true))

      Then("the event log holds the run's start, its run events assigned to the run, and its end, in that order")
      EventLogComparison.mismatchWhenIs(
        assignedToTheRun(decoded(lines)),
        built(
          """
          run started
          run: RunStarting(testCount: 0)
          run: RunCompleted
          run ended completed
          """
        )
      ) shouldBe None
    }

    Scenario("The command-line runner, given a suite by name, writes the suite's structure and events between the run's events") {
      Given("a suite whose one property succeeds")
      When("the command-line runner runs it by name with the runner argument")
      val lines = eventLogLinesOf(runByDoRunRunRunDaDoRunRun(List("samples.SqrtPropSpec"), withEventLog = true))

      Then("the event log is the run's start, its run events assigned to the run with the suite's structure and events between them, and its end")
      EventLogComparison.mismatchWhenIs(
        decoded(lines),
        built(
          """
          run started
          run: RunStarting(testCount: 1)
          structure
            suite "SqrtPropSpec", class "samples.SqrtPropSpec"
              test "sqrt of a square is the root", label "- sqrt of a square is the root"
          suite "SqrtPropSpec": SuiteStarting
          test "sqrt of a square is the root": TestStarting
          test "sqrt of a square is the root": TestSucceeded
          suite "SqrtPropSpec": SuiteCompleted
          run: RunCompleted
          run ended completed
          """
        )
      ) shouldBe None
    }

    List("sequentially" -> None, "in parallel" -> Some(2)).foreach { (how, parallelThreadCount) =>
      Scenario(s"The events outside every suite are assigned to the run when the command-line runner discovers its suites and runs them $how") {
        Given("a runpath holding one suite, whose one test succeeds")
        val suitesOnTheRunpath = Set("samples.OneTestSpec")

        When(s"the command-line runner discovers and runs the runpath's suites $how, with the runner argument")
        val lines = eventLogLinesOf(runThroughDiscoverySuite(suitesOnTheRunpath, withEventLog = true, parallelThreadCount))

        Then("the event log holds the run's start, discovery's events, the run events and the discovery suite's own, and the run's end")
        EventLogComparison.mismatchWhenIs(
          assignedToTheRun(decoded(lines)),
          built(
            """
            run started
            run: DiscoveryStarting
            run: DiscoveryCompleted
            run: RunStarting(testCount: 1)
            run: SuiteStarting
            run: SuiteCompleted
            run: RunCompleted
            run ended completed
            """
          )
        ) shouldBe None
      }
    }

    Rule("A run reports each test class that it starts on") {

      Scenario("A run reports a test class before it builds the class's suite") {
        Given("`LedgerSuite` is the next test class of a run")
        val run = new RunUnderWay
        val eventLogDuringBuild = new AtomicReference(Vector.empty[TestEventLogEvent])
        LedgerSuite.whenBuilt.set(() => eventLogDuringBuild.set(run.eventLog))

        When("the run builds the suite of `LedgerSuite`")
        run.isGiven(classOf[LedgerSuite])
        run.end()

        Then("the run's test event log should already report that the run starts on `LedgerSuite`")
        eventLogDuringBuild.get should contain(startOn(classOf[LedgerSuite]))
      }

      Scenario("A run reports a test class that runs in a wrapper suite by the class's own name") {
        Given("`LedgerSuite` has the annotation `@WrapWith`, which names the wrapper suite `RetryingSuite`")
        val run = new RunUnderWay

        When("the run builds the suite of `LedgerSuite`")
        run.isGiven(classOf[WrappedLedgerSuite])
        run.end()

        Then("the run's test event log should report that the run starts on `LedgerSuite`")
        run.eventLog should contain(startOn(classOf[WrappedLedgerSuite]))

        But("the run's test event log should not report that the run starts on `RetryingSuite`")
        run.eventLog should not contain startOn(classOf[RetryingSuite])
      }

      statesInWhichARunDoesNotStartOnInvoiceSuite.foreach { example =>
        Scenario(s"A run does not report a test class that it does not start on: ${example.state}") {
          Given(example.state)
          val run = new RunUnderWay
          example.classesGivenBefore.foreach(run.isGiven(_))

          When("the run is given `InvoiceSuite`")
          run.isGiven(classOf[InvoiceSuite], example.invoiceSuiteIsExplicitlySpecified)
          run.end()

          Then("the run's test event log should not report that the run starts on `InvoiceSuite`")
          run.eventLog should not contain startOn(classOf[InvoiceSuite])
        }
      }

      classesThatARunRejects.foreach { example =>
        Scenario(s"A run does not report ${example.description}") {
          val run = new RunUnderWay
          When(s"the run is given ${example.description}")
          Then("the run rejects the class")
          an[IllegalArgumentException] should be thrownBy run.isGivenClassNamed(example.className)
          run.end()

          And("the run's test event log should not report that the run starts on a test class")
          run.eventLog.collect { case starting: TestEventLogEvent.TestClassStarting => starting } shouldBe empty
        }
      }
    }

    Rule("A suite that aborts does not end its run") {

      Scenario("The next test class runs after a suite aborts with a `StackOverflowError`") {
        Given("a run was given `LedgerSuite` and then `InvoiceSuite`")
        val run = new RunUnderWay
        val testClasses = Seq(classOf[OverflowingLedgerSuite], classOf[InvoiceSuite])

        When("the test \"overflows\" of `LedgerSuite` throws a `StackOverflowError`")
        testClasses.foreach(testClass => runCatchingWhatItThrows(run.isGiven(testClass)))
        run.end()

        Then("every test of `InvoiceSuite` should succeed")
        testsOfInvoiceSuiteThatSucceeded(run.eventLog) shouldBe Vector(TestName("totals"), TestName("taxes"))
      }
    }
  }

  Feature("A run that ends before its runner sends RunStarting") {

    val missingRunAgainFile = "no-such-file"

    val runsThatAbortEarly = List(
      EarlyAbortedRun("a custom reporter class that does not exist", List("-C", "samples.NoSuchReporter"), noRunAgainFileToRead),
      EarlyAbortedRun("a file of suites to run again that does not exist", List("-A", missingRunAgainFile), readerFindingNoFileNamed(missingRunAgainFile))
    )

    runsThatAbortEarly.foreach { run =>
      Scenario(s"A run by the command-line runner given ${run.description} ends aborted") {
        val eventLog = new InMemoryEventLogToStart(eventLogFileLeftUnopened)
        When(s"the command-line runner is given ${run.description}, and the runner argument")
        val allTestsPassed = runnerRunStartingEventLogWith(run.arguments ++ runnerArgument(eventLogFileLeftUnopened), eventLog.start, run.readRunAgainFile)

        Then("it returns that not all tests passed")
        allTestsPassed shouldBe false

        And("the event log is the run's start, its RunAborted assigned to the run, and that the run ended aborted")
        EventLogComparison.mismatchWhenIs(
          decoded(eventLog.lines),
          built(
            """
            run started
            run: RunAborted
            run ended aborted
            """
          )
        ) shouldBe None
      }
    }

    Scenario("A build tool's runner that fails at construction leaves an event log that holds only the run's start") {
      val eventLog = new InMemoryEventLogToStart(eventLogFileLeftUnopened)
      When("a build tool's runner is constructed with a custom reporter class that does not exist, and the runner argument")
      Then("its construction fails")
      an[IllegalArgumentException] should be thrownBy
        frameworkRunnerStartingEventLogWith(List("-C", "samples.NoSuchReporter") ++ runnerArgument(eventLogFileLeftUnopened), eventLog.start)

      And("the event log is the run's start")
      EventLogComparison.mismatchWhenIs(decoded(eventLog.lines), built("run started")) shouldBe None

      And("the event log file is not held open, so it can be moved")
      eventLog.isClosed shouldBe true
    }
  }

  Feature("A build tool's run whose done() throws before it sends RunCompleted") {

    Scenario("A build tool's runner whose done() is interrupted while it waits for a sub-process's events closes its event log") {
      val eventLog = new InMemoryEventLog
      eventsReportedByScalaTestRunnerAlongside(Some(eventLog.emitter)) { runner =>
        Given("a build tool's runner constructed with the runner argument, waiting for the events of a sub-process")
        // done() waits for the thread that relays a sub-process's events, so a thread blocked on a latch stands in for it.
        val subProcessEventsEnd = new CountDownLatch(1)
        val serverThread = new Thread(
          () => {
            subProcessEventsEnd.await(runTimeLimitSeconds, TimeUnit.SECONDS)
            ()
          },
          "waits as a sub-process's server thread"
        )
        serverThread.setDaemon(true)
        serverThread.start()
        runner.serverThread.set(Some(serverThread))
        try {
          When("its done() is called by a thread that has been interrupted")
          Then("done() throws InterruptedException")
          Thread.currentThread.interrupt()
          try an[InterruptedException] should be thrownBy runner.done() finally Thread.interrupted()

          And("the event log is the run's start and its RunStarting, without the run's end")
          EventLogComparison.mismatchWhenIs(
            decoded(eventLog.lines),
            built(
              """
              run started
              run: RunStarting(testCount: 0)
              """
            )
          ) shouldBe None

          And("the event log file is not held open, so it can be moved")
          eventLog.isClosed shouldBe true
        } finally {
          subProcessEventsEnd.countDown()
          serverThread.join(TimeUnit.SECONDS.toMillis(runTimeLimitSeconds))
          runner.dispatchReporter.dispatchDisposeAndWaitUntilDone()
          runner.execSvc.shutdown()
        }
      }
    }
  }

  Feature("A build tool's run that a test stops") {

    Scenario("A build tool's run whose first suite requests a stop gives its later suite no structure") {
      Given("StopSuite, whose failing first test requests a stop through StopOnFailure")
      And("AddSuite")
      When("a build tool runs them, in that order, in one run with the runner argument")
      val run = runByScalaTestRunner(List("org.scalatest.samples.StopSuite", "samples.AddSuite"), withEventLog = true)
      val events = decoded(eventLogLinesOf(run))

      Then("the event log gives StopSuite a structure")
      classNamesGivenTo("StopSuite", events) shouldBe Vector("org.scalatest.samples.StopSuite")

      And("the event log gives AddSuite no structure")
      classNamesGivenTo("AddSuite", events) shouldBe empty
    }

    Scenario("A build tool's run whose suite requests a stop ends the events assigned to the run with RunStopped") {
      Given("StopSuite, whose failing first test requests a stop through StopOnFailure")
      When("a build tool runs it with the runner argument")
      val lines = eventLogLinesOf(runByScalaTestRunner(List("org.scalatest.samples.StopSuite"), withEventLog = true))

      Then("the last event the event log assigns to the run is RunStopped")
      val runEvents = decoded(lines).collect { case runEvent @ TestEventLogEvent.ScalaTestEvent(None, _) => runEvent }
      EventLogComparison.mismatchWhenIs(runEvents.takeRight(1), built("run: RunStopped")) shouldBe None
    }
  }

  Feature("A run whose sub-process stops") {

    Scenario("A build tool's runner relays a sub-process's RunStopped and still ends its event log with its own RunCompleted") {
      val eventLog = new InMemoryEventLog
      eventsReportedByScalaTestRunnerAlongside(Some(eventLog.emitter)) { runner =>
        Given("a build tool's runner constructed with the runner argument, waiting for the events of a sub-process")
        When("the sub-process sends RunStopped, and the runner is done")
        // The runner's server thread relays a sub-process's RunStopped to its dispatch reporter, as here.
        runner.dispatchReporter(RunStopped(new Ordinal(0)))
        runner.done()
      }

      Then("the event log is the run's start, its RunStarting, its RunCompleted and its end, completed")
      EventLogComparison.mismatchWhenIs(
        decoded(eventLog.lines),
        built(
          """
          run started
          run: RunStarting(testCount: 0)
          run: RunCompleted
          run ended completed
          """
        )
      ) shouldBe None
    }
  }

  Feature("A sub-process runner") {

    Scenario("A build tool's runner given remote arguments has no event log to write") {
      Given("the runner argument names an event log file")
      val eventLogFileOfArgument = Some(eventLogFileLeftUnopened.toString)

      And("the remote arguments are a host and a port, as sbt's main runner gives a sub-process it forks")
      val remoteArguments = Array("localhost", "5005")

      When("a build tool's runner chooses its event log from those arguments")
      val eventLogFileOfRunner = Framework.testEventLogFileOfRunner(eventLogFileOfArgument, remoteArguments)

      Then("the runner has no event log to write")
      eventLogFileOfRunner shouldBe None
    }
  }

  Feature("A JVM that has no ProcessHandle") {

    val messageWithoutProcessHandle = s"Cannot write the test event log $eventLogFileInMissingFolder: this JVM has no java.lang.ProcessHandle"

    Scenario("A build tool's runner given the runner argument fails at construction") {
      When("a build tool's runner is constructed with the runner argument")
      val failure = the[IllegalStateException] thrownBy
        frameworkRunnerStartingEventLogWith(runnerArgument(eventLogFileInMissingFolder), startWithoutProcessHandle)

      Then("it fails, saying why")
      failure should have message messageWithoutProcessHandle

      And("it creates no file")
      failure.getCause should be theSameInstanceAs noProcessHandle
    }

    Scenario("The command-line runner given the runner argument fails before it runs a suite") {
      When("the command-line runner is given a suite and the runner argument")
      val failure = the[IllegalStateException] thrownBy
        runnerRunStartingEventLogWith(List("-s", "samples.SqrtPropSpec") ++ runnerArgument(eventLogFileInMissingFolder), startWithoutProcessHandle)

      Then("it fails, saying why")
      failure should have message messageWithoutProcessHandle

      And("it creates no file")
      failure.getCause should be theSameInstanceAs noProcessHandle
    }
  }

  Feature("The reporter ScalaTest uses when none is configured") {

    Scenario("A build tool's run given the runner argument and no reporter writes nothing to the loggers") {
      Given("a suite whose one property succeeds")
      When("a build tool runs it with no argument, and again with the runner argument alone")
      val loggerWithoutArgument = new RecordingLogger
      val runnerWithoutArgument = frameworkRunnerStartingEventLogWith(Nil, new InMemoryEventLogToStart(eventLogFileLeftUnopened).start)
      execute(runnerWithoutArgument, "samples.SqrtPropSpec", loggerWithoutArgument)
      runnerWithoutArgument.done()
      val loggerWithArgument = new RecordingLogger
      val runnerWithArgument = frameworkRunnerStartingEventLogWith(runnerArgument(eventLogFileLeftUnopened), new InMemoryEventLogToStart(eventLogFileLeftUnopened).start)
      execute(runnerWithArgument, "samples.SqrtPropSpec", loggerWithArgument)
      runnerWithArgument.done()

      Then("the loggers receive the suite's lines without the runner argument")
      loggerWithoutArgument.lines.map(_.replaceAll("\u001b\\[[0-9;]*m", "")) shouldBe
        Vector("SqrtPropSpec:", "- sqrt of a square is the root")

      And("the loggers receive nothing with it")
      loggerWithArgument.lines shouldBe Vector.empty
    }

    Scenario("A build tool's run given the runner argument returns no end-of-run summary") {
      Given("a suite whose one property succeeds")
      When("a build tool runs it with no argument, and again with the runner argument alone")
      val summaryWithoutArgument = runByScalaTestRunner(List("samples.SqrtPropSpec"), withEventLog = false).summary
      val summaryWithArgument = runByScalaTestRunner(List("samples.SqrtPropSpec"), withEventLog = true).summary

      Then("done() returns the end-of-run summary without the runner argument")
      summaryWithoutArgument should include("Run completed in")

      And("done() returns nothing with it")
      summaryWithArgument shouldBe ""
    }

    Scenario("The command-line runner rejects the graphic reporter given alongside the runner argument") {
      val eventLog = new InMemoryEventLogToStart(eventLogFileLeftUnopened)
      When("the command-line runner is given -g and the runner argument")
      val rejection = the[IllegalArgumentException] thrownBy
        runnerRunStartingEventLogWith(List("-g") ++ runnerArgument(eventLogFileLeftUnopened), eventLog.start)

      Then("it fails, naming both")
      rejection should have message "The graphic reporter (-g) is not supported with --test-event-log."

      And("it writes no event log")
      eventLog.wasStarted shouldBe false
    }
  }
}

private[tools] object TestEventLogRunSpec {

  object LedgerSuite {
    val whenBuilt: AtomicReference[() => Unit] = new AtomicReference(() => ())
  }

  @DoNotDiscover
  final class LedgerSuite extends AnyFunSuite {

    LedgerSuite.whenBuilt.get.apply()
  }

  @DoNotDiscover
  @WrapWith(classOf[RetryingSuite])
  final class WrappedLedgerSuite extends AnyFunSuite

  @DoNotDiscover
  final class RetryingSuite(wrapped: Class[? <: Suite]) extends Suite

  @DoNotDiscover
  final class SuiteOfNamedLedger(ledgerName: String) extends AnyFunSuite

  @DoNotDiscover
  final class StoppingLedgerSuite extends AnyFunSuite with StopOnFailure {

    test("fails")(fail())
  }

  @DoNotDiscover
  final class OverflowingLedgerSuite extends AnyFunSuite {

    test("overflows")(throw new StackOverflowError)
  }

  @DoNotDiscover
  final class InvoiceSuite extends AnyFunSuite {

    test("totals")(succeed)

    test("taxes")(succeed)
  }
}
