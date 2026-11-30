package org.scalatest.tools

import java.io.FileNotFoundException
import java.io.ObjectOutputStream
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import org.scalatest.GivenWhenThen
import org.scalatest.events.EventLogComparison
import org.scalatest.events.Ordinal
import org.scalatest.events.RunCompleted
import org.scalatest.events.RunStopped
import org.scalatest.events.TestEventLogEvent
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers
import sbt.testing.Runner as SbtRunner

final class TestEventLogRunSpec extends AnyFeatureSpec with GivenWhenThen with Matchers with TestEventLogRuns {

  private final case class EndedRun(suiteClassName: String, description: String, launch: Launch, ended: String)

  private final case class EarlyAbortedRun(description: String, arguments: List[String], readRunAgainFile: String => List[Memento])

  private val runsThatEnd = List(
    EndedRun("samples.SqrtPropSpec", "a suite whose one property succeeds", Launch.ByFramework, "completed"),
    EndedRun("samples.SqrtPropSpec", "a suite whose one property succeeds", Launch.ByRunner, "completed"),
    EndedRun("samples.AbortSuite", "a suite whose one test throws OutOfMemoryError", Launch.ByRunner, "aborted"),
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

  private def readerFindingNoFileNamed(missingFileName: String): String => List[Memento] = fileName => {
    if (fileName == missingFileName) throw new FileNotFoundException(s"$fileName (No such file or directory)")
    else noRunAgainFileToRead(fileName)
  }

  private def endThreadsLeftByDoneThrowing(runner: SbtRunner, subProcessServer: Array[String]): Unit = {
    val scalaTestRunner = runner.asInstanceOf[Framework#ScalaTestRunner]
    val socket = new Socket(subProcessServer(0), subProcessServer(1).toInt)
    try {
      val events = new ObjectOutputStream(socket.getOutputStream)
      // The server thread is no daemon, and ends only when it reads RunCompleted, RunStopped or RunAborted.
      events.writeObject(RunCompleted(new Ordinal(1)))
      events.flush()
      scalaTestRunner.serverThread.get.foreach(_.join(TimeUnit.SECONDS.toMillis(runTimeLimitSeconds)))
    } finally {
      socket.close()
      scalaTestRunner.dispatchReporter.dispatchDisposeAndWaitUntilDone()
    }
  }

  Feature("The run in its test event log") {

    Scenario("A build tool's runner writes the run's start when it is constructed") {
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
        thisProcess
        Given(run.description)
        TemporaryEventLog.in { eventLogFile =>
          When(s"${run.launch.named} runs it with the runner argument")
          launched(run.launch, run.suiteClassName, runnerArgument(eventLogFile))
          val lines = TemporaryEventLog.lines(eventLogFile)

          Then(s"the event log's last event is that the run ended ${run.ended}")
          lines.last shouldBe TestEventLogLine.runEnded(run.ended)
          EventLogComparison.mismatchWhenIs(decoded(lines).takeRight(1), built(s"run ended ${run.ended}")) shouldBe None
        }
      }
    }

    Scenario("The events of a build tool's run that fall outside every suite are assigned to the run") {
      thisProcess
      Given("a suite whose one property succeeds")
      TemporaryEventLog.in { eventLogFile =>
        When("a build tool runs it with the runner argument")
        launched(Launch.ByFramework, "samples.SqrtPropSpec", runnerArgument(eventLogFile))

        Then("the event log holds the run's start, its run events assigned to the run, and its end, in that order")
        EventLogComparison.mismatchWhenHoldsInOrder(
          eventLogOf(eventLogFile),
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

    Scenario("The command-line runner, given a suite by name, writes the suite's structure and events between the run's events") {
      thisProcess
      Given("a suite whose one property succeeds")
      TemporaryEventLog.in { eventLogFile =>
        When("the command-line runner runs it by name with the runner argument")
        launched(Launch.ByRunner, "samples.SqrtPropSpec", runnerArgument(eventLogFile))

        Then("the event log is the run's start, its run events assigned to the run with the suite's structure and events between them, and its end")
        EventLogComparison.mismatchWhenIs(
          eventLogOf(eventLogFile),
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
    }

    List("sequentially" -> Nil, "in parallel" -> List("-P2")).foreach { (how, parallelArguments) =>
      Scenario(s"The events outside every suite are assigned to the run when the command-line runner discovers its suites and runs them $how") {
        thisProcess
        TemporaryEventLog.in { eventLogFile =>
          Given("a runpath holding one suite, whose one test succeeds")
          withRunpathOfOneSuite(eventLogFile.resolveSibling("runpath")) { runpath =>
            When(s"the command-line runner discovers and runs the runpath's suites $how, with the runner argument")
            runnerRun(List("-R", runpath) ++ parallelArguments ++ runnerArgument(eventLogFile))

            Then("the event log holds the run's start, discovery's events, the run events and the discovery suite's own, and the run's end")
            EventLogComparison.mismatchWhenHoldsInOrder(
              eventLogOf(eventLogFile),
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
      thisProcess
      TemporaryEventLog.in { eventLogFile =>
        Given("a build tool's runner constructed with the runner argument, waiting for the events of a sub-process")
        val runner = frameworkRunner(runnerArgument(eventLogFile))
        val subProcessServer = runner.remoteArgs()
        try {
          When("its done() is called by a thread that has been interrupted")
          Then("done() throws InterruptedException")
          Thread.currentThread.interrupt()
          try an[InterruptedException] should be thrownBy runner.done() finally Thread.interrupted()

          And("the event log is the run's start and its RunStarting, without the run's end")
          EventLogComparison.mismatchWhenIs(
            eventLogOf(eventLogFile),
            built(
              """
              run started
              run: RunStarting(testCount: 0)
              """
            )
          ) shouldBe None

          And("the event log file is not held open, so it can be moved")
          val moved = Files.move(eventLogFile, eventLogFile.resolveSibling("moved.log"))
          TemporaryEventLog.namesIn(moved.getParent) shouldBe Set("moved.log")
        } finally {
          endThreadsLeftByDoneThrowing(runner, subProcessServer)
        }
      }
    }
  }

  Feature("A build tool's run that a test stops") {

    Scenario("A build tool's run whose first suite requests a stop gives its later suite no structure") {
      thisProcess
      Given("StopSuite, whose failing first test requests a stop through StopOnFailure")
      And("AddSuite")
      TemporaryEventLog.in { eventLogFile =>
        When("a build tool runs them, in that order, in one run with the runner argument")
        frameworkRunSummary(runnerArgument(eventLogFile))(executeInOrder(_, List("org.scalatest.samples.StopSuite", "samples.AddSuite")))
        val events = eventLogOf(eventLogFile)

        Then("the event log gives StopSuite a structure")
        classNamesGivenTo("StopSuite", events) shouldBe Vector("org.scalatest.samples.StopSuite")

        And("the event log gives AddSuite no structure")
        classNamesGivenTo("AddSuite", events) shouldBe empty
      }
    }

    Scenario("A build tool's run whose suite requests a stop ends the events assigned to the run with RunStopped") {
      thisProcess
      Given("StopSuite, whose failing first test requests a stop through StopOnFailure")
      TemporaryEventLog.in { eventLogFile =>
        When("a build tool runs it with the runner argument")
        launched(Launch.ByFramework, "org.scalatest.samples.StopSuite", runnerArgument(eventLogFile))

        Then("the last event the event log assigns to the run is RunStopped")
        val runEvents = eventLogOf(eventLogFile).collect { case runEvent @ TestEventLogEvent.ScalaTestEvent(None, _) => runEvent }
        EventLogComparison.mismatchWhenIs(runEvents.takeRight(1), built("run: RunStopped")) shouldBe None
      }
    }
  }

  Feature("A run whose sub-process stops") {

    Scenario("A build tool's runner relays a sub-process's RunStopped and still ends its event log with its own RunCompleted") {
      thisProcess
      TemporaryEventLog.in { eventLogFile =>
        Given("a build tool's runner constructed with the runner argument, waiting for the events of a sub-process")
        val runner = frameworkRunner(runnerArgument(eventLogFile))
        val subProcessServer = runner.remoteArgs()

        When("the sub-process sends RunStopped, and the runner is done")
        val socket = new Socket(subProcessServer(0), subProcessServer(1).toInt)
        try {
          val events = new ObjectOutputStream(socket.getOutputStream)
          events.writeObject(RunStopped(new Ordinal(0)))
          events.flush()
          runner.asInstanceOf[Framework#ScalaTestRunner].serverThread.get.foreach(_.join(TimeUnit.SECONDS.toMillis(runTimeLimitSeconds)))
        } finally {
          socket.close()
        }
        runner.done()

        Then("the event log is the run's start, its RunStarting, its RunCompleted and its end, completed")
        EventLogComparison.mismatchWhenIs(
          eventLogOf(eventLogFile),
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
      val runnerWithoutArgument = frameworkRunnerStartingEventLogWith(Nil, noEventLogToStart)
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
      thisProcess
      Given("a suite whose one property succeeds")
      TemporaryEventLog.in { eventLogFile =>
        When("a build tool runs it with no argument, and again with the runner argument alone")
        val runnerWithoutArgument = frameworkRunner(Nil)
        execute(runnerWithoutArgument, "samples.SqrtPropSpec", new RecordingLogger)
        val summaryWithoutArgument = runnerWithoutArgument.done()
        val runnerWithArgument = frameworkRunner(runnerArgument(eventLogFile))
        execute(runnerWithArgument, "samples.SqrtPropSpec", new RecordingLogger)
        val summaryWithArgument = runnerWithArgument.done()

        Then("done() returns the end-of-run summary without the runner argument")
        summaryWithoutArgument should include("Run completed in")

        And("done() returns nothing with it")
        summaryWithArgument shouldBe ""
      }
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
