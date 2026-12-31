package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.events.CapturedStream
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableRunSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  import HumanReadableRunSpec.*

  private def linesFromRunLineOf(output: ColourMarkedOutput): String =
    ConsolidatedRuns.withLeastIndentationDropped(output.plainTreeLines.dropWhile(_.trim != "Run 1:")).mkString("\n")

  private val calculatorSuite: BuiltNode.Suite = suiteNode("CalculatorSuite")(testNode("adds two numbers", BuiltExecution.succeeded))

  private def outputOfSqrtPropSpecRunWith(rootAttachments: Attachments): ColourMarkedOutput =
    outputOfModule(builtModule(Vector(sqrtPropSpecRun)), rootAttachments)

  private val failuresAndCapturedLines = AttachedInOrder(
    Attached.Failure("evaluator lost"),
    Attached.Line(CapturedIO.Stderr("warn: slow discovery")),
    Attached.Line(CapturedIO.Stdout("discovering tests")),
    Attached.Failure("evaluation failed, caused by java.lang.InterruptedException")
  )

  Feature("A run's line") {

    Scenario("A captured line fed before one of the run's messages comes before that message") {
      Given("an event log of a completed run with an alert attached to the run")
      And("a stdout line fed before the alert, and a stderr line fed after it")
      When("the library consolidates it")
      val output = outputOfRunFrom(runWithAlertBetweenCapturedLines*)

      Then("the run's line holds the suite, then the stdout line, the alert and the stderr line, in the order fed")
      output should showLines(
        """Run 1:
          |  CalculatorSuite:
          |  [stdout] dividing now
          |  [alert] Test still running after 1 minute, 2 seconds: suite name: CalculatorSuite, test name: adds two numbers.
          |  [stderr] warn: slow""".stripExpectedMargin
      )
    }

    Scenario("Captured stdout and stderr lines keep the order they were fed, wherever they are fed among the events") {
      Given("an event log holding `run started`, then `run ended completed`, consolidated as a run of the module `core.test`")
      And("stderr, stdout and stderr lines captured, fed in that order at each combination of points among the event log's events")
      val runs = "run started\nrun ended completed".interleavingsWith(
        Vector(
          TestRunPart.CapturedLine(CapturedStream.Stderr, "SLF4J: No SLF4J providers were found."),
          TestRunPart.CapturedLine(CapturedStream.Stdout, "dividing now"),
          TestRunPart.CapturedLine(CapturedStream.Stderr, "warn: about to divide")
        )
      )
      runs should have size 10

      When("the library consolidates each")
      val outputs = runs.map(parts => outputOfRunFrom(parts*))

      Then("each run's line holds each line's stream and text, in the order fed, with stderr lines yellow")
      all(outputs) should showLines(
        """Run 1:
          |  [stderr] SLF4J: No SLF4J providers were found.
          |  [stdout] dividing now
          |  [stderr] warn: about to divide""".stripExpectedMargin
      )
      all(outputs.map(_.unindentedTreeLines.filter(_.contains("[stderr]")))) shouldBe Vector(
        "{yellow}[stderr] SLF4J: No SLF4J providers were found.{reset}",
        "{yellow}[stderr] warn: about to divide{reset}"
      )
    }

    Scenario("A captured line's terminator adds no line") {
      Given("a completed run of the module `core.test` that holds no suite")
      And("a stdout line captured with its `\\n` and a stderr line captured with its `\\r\\n`")
      val run = builtRun(output = Vector(stdout("dividing now\n"), stderr("warn: about to divide\r\n")))

      When("the library consolidates it")
      val output = outputOfRuns(run)

      Then("each line is shown without its terminator")
      output.plainSubtreeAt("Run 1:") shouldBe
        """Run 1:
          |  [stdout] dividing now
          |  [stderr] warn: about to divide""".stripExpectedMargin
    }

    Scenario("Captured lines sit after the lines for the run's suites, wherever they are fed among the events") {
      Given("an event log of a completed run of a suite with one test, consolidated as a run of the module `core.test`")
      And("a stdout line and a stderr line captured, fed in that order at each combination of points among the event log's events")
      val runs = calculatorSuiteEventLog.interleavingsWith(
        Vector(
          TestRunPart.CapturedLine(CapturedStream.Stdout, "dividing now"),
          TestRunPart.CapturedLine(CapturedStream.Stderr, "warn: slow")
        )
      )
      runs should have size 36

      When("the library consolidates each")
      val outputs = runs.map(parts => outputOfRunFrom(parts*))

      Then("each run's line holds the suite's lines, then the captured lines in the order fed")
      all(outputs.map(_.plainSubtreeAt("Run 1:"))) shouldBe
        """Run 1:
          |  CalculatorSuite:
          |    - adds two numbers
          |  [stdout] dividing now
          |  [stderr] warn: slow""".stripExpectedMargin
    }

    Scenario("A run's messages sit after the lines for its suites: info, note and markup in green, alerts in yellow") {
      Given("a completed run of CalculatorSuite that sends an info, a note, an alert and a markup message outside its suite")
      val messages = Vector(
        """InfoProvided(message: "discovered 1 suite")""",
        """NoteProvided(message: "using 4 threads")""",
        """AlertProvided(message: "Test still running after 1 minute, 2 seconds: suite name: CalculatorSuite, test name: adds two numbers.")""",
        """MarkupProvided(text: "*all added*")"""
      ).map(runMessage)
      val run = builtRun(Vector(calculatorSuite), output = messages)

      When("the library consolidates it")
      val output = outputOfRuns(run)

      Then("the run's line holds the suite's lines, then each message marked with its kind, in the order sent")
      output.plainSubtreeAt("Run 1:") shouldBe
        """Run 1:
          |  CalculatorSuite:
          |    - adds two numbers
          |  [info] discovered 1 suite
          |  [note] using 4 threads
          |  [alert] Test still running after 1 minute, 2 seconds: suite name: CalculatorSuite, test name: adds two numbers.
          |  [markup] *all added*""".stripExpectedMargin
    }

    Scenario("A completed run with no output attached shows no line, so its suites sit under the module's line") {
      Given("an event log of a completed run holding run events and a DiscoverySuite's events, all assigned to the run")
      val eventLog = completedRunWithDiscoverySuiteEventLog

      When("the library consolidates it")
      val output = outputOfRunFrom(eventLog)

      Then("the suite sits directly under the module's line, and the output holds no run's line")
      output should showLines(
        """[core.test]
          |  SqrtPropSpec:""".stripExpectedMargin
      )
      output.plainTreeLines.map(_.trim) should not contain "Run 1:"
    }

    Scenario("Each run given no worker shows its own suites and output under its own line, numbered in the order the runs were added") {
      Given("two runs of one module, neither given a worker, each with a suite and a stdout line, the first run's suite sorting after the second's")
      val firstRun = runHoldingSuitesNamed("ZetaSuite").copy(output = Vector(stdout("from the first run")))
      val secondRun = runHoldingSuitesNamed("AlphaSuite").copy(output = Vector(stdout("from the second run")))

      When("the library consolidates them")
      val output = outputOfRuns(firstRun, secondRun)

      Then("the module shows Run 1: with the first run's suite and line, then Run 2: with the second's")
      output should showLines(
        """Run 1:
          |  ZetaSuite:
          |  [stdout] from the first run
          |Run 2:
          |  AlphaSuite:
          |  [stdout] from the second run""".stripExpectedMargin
      )
    }

    Scenario("A module's runs are numbered by fork group, then worker index, whatever order they were added in") {
      Given("three runs, each with a suite and a stdout line, added with fork group and worker index (1, 0), then (0, 1), then (0, 0)")
      val firstAdded = runHoldingSuitesNamed("FirstAdded").copy(worker = Some(workerAt(1, 0)), output = Vector(stdout("from fork group 1, worker 0")))
      val secondAdded = runHoldingSuitesNamed("SecondAdded").copy(worker = Some(workerAt(0, 1)), output = Vector(stdout("from fork group 0, worker 1")))
      val thirdAdded = runHoldingSuitesNamed("ThirdAdded").copy(worker = Some(workerAt(0, 0)), output = Vector(stdout("from fork group 0, worker 0")))

      When("the library consolidates them")
      val output = outputOfRuns(firstAdded, secondAdded, thirdAdded)

      Then("the module shows Run 1: for the last run added, Run 2: for the second and Run 3: for the first")
      output should showLines(
        """Run 1:
          |  ThirdAdded:
          |Run 2:
          |  SecondAdded:
          |Run 3:
          |  FirstAdded:""".stripExpectedMargin
      )
    }

    Scenario("A run keeps its number when an earlier run of its module shows no line") {
      Given("two runs of one module, the first completed with no output, the second with a stdout line")
      val runWithNoOutput = builtRun()
      val runWithStdoutLine = builtRun(output = Vector(stdout("dividing now")))

      When("the library consolidates them")
      val output = outputOfRuns(runWithNoOutput, runWithStdoutLine)

      Then("the second run's line is Run 2:")
      output should showLines(
        """Run 2:
          |  [stdout] dividing now""".stripExpectedMargin
      )
    }
  }

  Feature("Runs that abort or stop") {

    Scenario("A run aborted by a test's fatal error shows its open nodes as incomplete, and its abort last under the run's line") {
      Given("a run aborted while a suite, two scopes and a test were open")
      And("the run reported that it aborted")
      And("a captured stderr line was fed after the run's alert that the test was still running")
      When("the library consolidates it")
      val output = outputOfRunFrom(abortedRun*)

      Then("the open nodes are aborted, with the reason incomplete; the nodes that never started are not run, with the reason could not start; and the run's abort comes last under the run's line")
      linesFromRunLineOf(output) shouldBe
        """Run 1:
          |  AbortingFunSpec:
          |    A Stack *** ABORTED *** (incomplete)
          |      when empty *** ABORTED *** (incomplete)
          |        - is empty
          |        - throws on pop *** ABORTED *** (incomplete)
          |        - has size 0 *** NOT RUN *** (could not start)
          |      when full *** NOT RUN *** (could not start)
          |        (1 test not run)
          |    samples.AbortingFunSpec *** ABORTED *** (incomplete)
          |  [alert] Test still running after 1 minute, 2 seconds: suite name: AbortingFunSpec, test name: A Stack when empty throws on pop.
          |  [stderr] OpenJDK 64-Bit Server VM warning: CodeCache is full.
          |  *** RUN ABORTED ***
          |    An exception or error caused a run to abort: Java heap space 
          |    java.lang.OutOfMemoryError: Java heap space
          |      ...""".stripExpectedMargin
    }

    Scenario("A run that stops between two nested suites shows the second as not run, with the reason run stopped, and its stop last under the run's line") {
      Given("an event log of a run that stops after the first of two nested suites")
      When("the library consolidates it")
      val output = outputOfRunFrom(stoppedRun)

      Then("the suite that never started is not run, with the reason run stopped, and the run's stop comes last under the run's line")
      linesFromRunLineOf(output) shouldBe
        """Run 1:
          |  OuterSuites:
          |    Inner1Suite:
          |      - inner one
          |    Inner2Suite:
          |      samples.Inner2Suite *** NOT RUN *** (run stopped)
          |      (1 test not run)
          |  *** RUN STOPPED ***""".stripExpectedMargin
    }

    Scenario("A run that ends aborted without a RunAborted shows only its abort line under the run's line") {
      Given("an event log of a run that starts and ends aborted")
      When("the library consolidates it")
      val output = outputOfRunFrom(TestRunPart.Events("run started\nrun ended aborted"))

      Then("the run's line holds only the run's abort line")
      linesFromRunLineOf(output) shouldBe
        """Run 1:
          |  *** RUN ABORTED ***""".stripExpectedMargin
    }
  }

  Feature("The root") {

    Scenario("A line captured from a runner that is not a run sits under the root's line, after the module's lines") {
      Given("an event log of a completed run of SqrtPropSpec, consolidated as a run of the module `core.test`")
      And("the root's captured output is the stdout line `discovering tests`")
      val rootOutput = CapturedIO.Stdout("discovering tests")

      When("the library consolidates it")
      val output = outputOfSqrtPropSpecRunWith(Attachments(Vector.empty, Vector(rootOutput)))

      Then("the root's line heads the module's lines, then the root's captured line")
      output.plainTree shouldBe
        """Consolidated tests:
          |  [core.test]
          |    SqrtPropSpec:
          |      - sqrt of a square is the root
          |  [stdout] discovering tests""".stripExpectedMargin
    }

    Scenario("After the lines for each module, the root's captured lines then its failures, each in the order attached") {
      Given("an event log of a completed run of SqrtPropSpec, consolidated as a run of the module `core.test`")
      And(s"the root has these attached, in this order:\n${failuresAndCapturedLines.table}")

      When("the library consolidates it")
      val output = outputOfSqrtPropSpecRunWith(failuresAndCapturedLines.attachments)

      Then("the root's captured lines come in the order attached, then its abort with each failure's message in the order attached")
      output should showLines(
        """[stderr] warn: slow discovery
          |[stdout] discovering tests
          |*** CONSOLIDATED TESTS ABORTED ***
          |  evaluator lost
          |  evaluation failed, caused by java.lang.InterruptedException""".stripExpectedMargin
      )
    }

    Scenario("A run's line sits one level deeper under the root's line") {
      Given("a run of the module `core.test` reported that it aborted")
      And("the stdout line `discovering tests` attached to the root")
      val rootAttachments = Attachments(Vector.empty, Vector(CapturedIO.Stdout("discovering tests")))

      When("the library consolidates it")
      val output = outputOfModule(builtModule(Vector(runEndedAborted)), rootAttachments)

      Then("the run's line and its abort sit under the module's line, itself under the root's line")
      output should showLines(
        """Consolidated tests:
          |  [core.test]
          |    Run 1:
          |      *** RUN ABORTED ***""".stripExpectedMargin
      )
    }

    Scenario("Nothing attached to the root leaves the output without the root's line") {
      Given("an event log of a completed run of SqrtPropSpec, consolidated as a run of the module `core.test`, with nothing attached to the root")
      val run = sqrtPropSpecRun

      When("the library consolidates it")
      val output = outputOfRuns(run)

      Then("the module's line is unindented and the output holds no root's line")
      output.plainTreeLines.headOption shouldBe Some("[core.test]")
      output.plainTreeLines.map(_.trim) should not contain "Consolidated tests:"
    }

    Scenario("A module with nothing to show under it shows only its line") {
      Given("the module `app.test` has no run")
      And("nothing is attached to `app.test`")
      When("the library consolidates it")
      val output = outputOfModule(builtModule(Vector.empty, name = ModuleName("app.test")))

      Then("the output should hold only the line of `app.test`")
      output.plainTree shouldBe "[app.test]"
    }

    Scenario("The module at the root of a build, which has an empty name, is shown as the root module") {
      Given("a module with an empty name")
      When("the library consolidates it")
      val output = outputOfModule(builtModule(Vector.empty, name = ModuleName("")))

      Then("the module's line is `[root module]`")
      output.plainTree shouldBe "[root module]"
    }
  }
}

private object HumanReadableRunSpec {

  val calculatorSuiteEventLog: String =
    """
    run started
    structure
      suite "CalculatorSuite", class "samples.CalculatorSuite"
        test "adds two numbers", label "- adds two numbers"
    suite "CalculatorSuite": SuiteStarting
    test "adds two numbers": TestStarting
    test "adds two numbers": TestSucceeded
    suite "CalculatorSuite": SuiteCompleted
    run ended completed
    """

  val completedRunWithDiscoverySuiteEventLog: String =
    """
    run started
    run: RunStarting
    run: DiscoveryStarting
    run: DiscoveryCompleted
    run: SuiteStarting
    structure
      suite "SqrtPropSpec", class "samples.SqrtPropSpec"
        test "sqrt of a square is the root", label "- sqrt of a square is the root"
    suite "SqrtPropSpec": SuiteStarting
    test "sqrt of a square is the root": TestStarting
    test "sqrt of a square is the root": TestSucceeded
    suite "SqrtPropSpec": SuiteCompleted
    run: SuiteCompleted
    run: RunCompleted
    run ended completed
    """

  val runWithAlertBetweenCapturedLines: Vector[TestRunPart] = Vector(
    TestRunPart.Events(
      """
      run started
      structure
        suite "CalculatorSuite", class "samples.CalculatorSuite"
          test "adds two numbers", label "- adds two numbers"
      suite "CalculatorSuite": SuiteStarting
      test "adds two numbers": TestStarting
      """
    ),
    TestRunPart.CapturedLine(CapturedStream.Stdout, "dividing now"),
    TestRunPart.Events(
      """
      run: AlertProvided(message: "Test still running after 1 minute, 2 seconds: suite name: CalculatorSuite, test name: adds two numbers.")
      """
    ),
    TestRunPart.CapturedLine(CapturedStream.Stderr, "warn: slow"),
    TestRunPart.Events(
      """
      test "adds two numbers": TestSucceeded
      suite "CalculatorSuite": SuiteCompleted
      run ended completed
      """
    )
  )

  val abortedRun: Vector[TestRunPart] = Vector(
    TestRunPart.Events(
      """
      run started
      structure
        suite "AbortingFunSpec", class "samples.AbortingFunSpec"
          scope "A Stack", label "A Stack"
            scope "when empty", label "when empty"
              test "is empty", label "- is empty"
              test "throws on pop", label "- throws on pop"
              test "has size 0", label "- has size 0"
            scope "when full", label "when full"
              test "pops last pushed", label "- pops last pushed"
      suite "AbortingFunSpec": SuiteStarting
      scope "A Stack": ScopeOpened
      scope "when empty": ScopeOpened
      test "is empty": TestStarting
      test "is empty": TestSucceeded
      test "throws on pop": TestStarting
      run: AlertProvided(message: "Test still running after 1 minute, 2 seconds: suite name: AbortingFunSpec, test name: A Stack when empty throws on pop.")
      """
    ),
    TestRunPart.CapturedLine(CapturedStream.Stderr, "OpenJDK 64-Bit Server VM warning: CodeCache is full."),
    TestRunPart.Events(
      """
      run: RunAborted(message: "An exception or error caused a run to abort: Java heap space ", throwable: java.lang.OutOfMemoryError "Java heap space")
      run ended aborted
      """
    )
  )

  val stoppedRun: TestRunPart = TestRunPart.Events(
    """
    run started
    structure
      suite "OuterSuites", class "samples.OuterSuites"
        suite "Inner1Suite", class "samples.Inner1Suite"
          test "inner one", label "- inner one"
        suite "Inner2Suite", class "samples.Inner2Suite"
          test "inner two", label "- inner two"
    suite "OuterSuites": SuiteStarting
    suite "Inner1Suite": SuiteStarting
    test "inner one": TestStarting
    test "inner one": TestSucceeded
    suite "Inner1Suite": SuiteCompleted
    suite "OuterSuites": SuiteCompleted
    run: RunStopped
    run ended stopped
    """
  )
}
