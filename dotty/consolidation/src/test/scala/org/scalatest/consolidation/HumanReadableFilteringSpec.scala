package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableFilteringSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  import FilteringCharacter.*
  import HumanReadableFilteringSpec.*

  private def filtered(output: OutputSink, filteringCharacters: FilteringCharacter*): HumanReadableOutputSink =
    HumanReadableOutputSink(_.writeTo(output), Set(FormattingCharacter.WithoutColour), filteringCharacters.toSet)

  private def outputUnder(filteringCharacters: FilteringCharacter*)(eventLog: String): OutputSink = {
    val output = new OutputSink
    val consolidation = Consolidation.start(Vector(filtered(output, filteringCharacters*)))
    consolidation.addRunOf(TestRunPart.Events(eventLog))
    consolidation.end()
    output
  }

  private def treeUnder(filteringCharacters: FilteringCharacter*)(eventLog: String): String =
    outputUnder(filteringCharacters*)(eventLog).linesWithoutSummaryLine.mkString("\n")

  private def linesUnder(filteringCharacters: FilteringCharacter*)(eventLog: String): Vector[String] =
    outputUnder(filteringCharacters*)(eventLog).linesWithoutSummaryLine.map(_.trim)

  Feature("Each filtering character omits the lines of what it names") {

    Scenario("Without a filtering character, every line is shown") {
      Given("a run of StackSpec, with a succeeded, a failed, an ignored and a pending test, messages of each kind and a pending scope with no tests")
      When("the library consolidates it into an output without filtering characters")
      val tree = treeUnder()(stackSpecRun)

      Then("every node and message has its line")
      tree shouldBe
        """[core.test]
          |  StackSpec:
          |    A stack
          |      - pushes
          |        [note] pushed
          |      - pops *** FAILED ***
          |        [info] checked
          |        [markup] popped
          |        [note] noted
          |        [alert] alerted
          |      - peeks !!! IGNORED !!!
          |      - clears (pending)
          |    A set
          |      when empty
          |        [info] built
          |        - has size 0
          |    A queue (pending)""".stripExpectedMargin
    }

    Scenario("`c` omits each succeeded test, with its messages") {
      Given("a run of StackSpec")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the succeeded test pushes and its note are omitted, and the failed test pops is kept")
      lines should contain noneOf ("- pushes", "[note] pushed", "- has size 0")
      lines should contain("- pops *** FAILED ***")
    }

    Scenario("`x` omits each ignored test") {
      Given("a run of StackSpec")
      When("the library consolidates it into an output with `x`")
      val lines = linesUnder(IgnoredTests)(stackSpecRun)

      Then("the ignored test peeks is omitted, and every other test is kept")
      lines should not contain "- peeks !!! IGNORED !!!"
      lines should contain allOf ("- pushes", "- pops *** FAILED ***", "- clears (pending)", "- has size 0")
    }

    Scenario("`e` omits each pending test") {
      Given("a run of StackSpec")
      When("the library consolidates it into an output with `e`")
      val lines = linesUnder(PendingTests)(stackSpecRun)

      Then("the pending test clears is omitted, and the pending scope A queue is kept")
      lines should not contain "- clears (pending)"
      lines should contain allOf ("- pops *** FAILED ***", "A queue (pending)")
    }

    Scenario("`o` omits each info message, and keeps notes and alerts") {
      Given("a run of StackSpec, whose test pops sends an info, a markup, a note and an alert")
      When("the library consolidates it into an output with `o`")
      val lines = linesUnder(InfoMessages)(stackSpecRun)

      Then("the info messages of the test pops and the scope when empty are omitted")
      lines should contain noneOf ("[info] checked", "[info] built")
      And("the markup, notes and alert are kept")
      lines should contain allOf ("[markup] popped", "[note] noted", "[note] pushed", "[alert] alerted")
    }

    Scenario("`m` omits each markup message") {
      Given("a run of StackSpec")
      When("the library consolidates it into an output with `m`")
      val lines = linesUnder(MarkupMessages)(stackSpecRun)

      Then("the markup of the test pops is omitted, and its info is kept")
      lines should not contain "[markup] popped"
      lines should contain("[info] checked")
    }

    Scenario("`r` omits each pending scope") {
      Given("a run of StackSpec, whose scope A queue is pending and holds no test")
      When("the library consolidates it into an output with `r`")
      val lines = linesUnder(PendingScopes)(stackSpecRun)

      Then("the pending scope is omitted, and the pending test clears is kept")
      lines should not contain "A queue (pending)"
      lines should contain allOf ("- clears (pending)", "- pops *** FAILED ***")
    }

    Scenario("Two filtering characters each omit the lines of what they name") {
      Given("a run of StackSpec")
      When("the library consolidates it into an output with `c` and `x`")
      val lines = linesUnder(SucceededTests, IgnoredTests)(stackSpecRun)

      Then("neither the succeeded test pushes nor the ignored test peeks is shown")
      lines should contain noneOf ("- pushes", "- peeks !!! IGNORED !!!")
    }

    Scenario("`o` and `m` omit a run's own info and markup, and keep its note and alert") {
      Given("a run that stopped, holding an info, a markup, a note and an alert of no suite")
      When("the library consolidates it into an output with `o` and `m`")
      val tree = treeUnder(InfoMessages, MarkupMessages)(stoppedRunWithMessages)

      Then("the run's line, its note and its alert are kept, and its info and markup are omitted")
      tree shouldBe
        """[core.test]
          |  Run 1:
          |    CalculatorSuite:
          |      - adds
          |    [note] using 4 threads
          |    [alert] running slowly
          |    *** RUN STOPPED ***""".stripExpectedMargin
    }

    Scenario("`o` omits a suite's info") {
      Given("a run of a suite that sends an info outside its test")
      val eventLog =
        """
        run started
        structure
          suite "CalculatorSuite", class "samples.CalculatorSuite"
            test "adds", label "- adds"
        suite "CalculatorSuite": SuiteStarting
        suite "CalculatorSuite": InfoProvided(message: "warming up")
        test "adds": TestStarting
        test "adds": TestSucceeded
        suite "CalculatorSuite": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it into an output with `o`")
      val tree = treeUnder(InfoMessages)(eventLog)

      Then("the suite's info is omitted")
      tree shouldBe
        """[core.test]
          |  CalculatorSuite:
          |    - adds""".stripExpectedMargin
    }

    Scenario("`c` omits each execution of a test that succeeded, and keeps each that failed") {
      Given("a run of a suite whose test retries failed, then succeeded when executed again")
      val eventLog =
        """
        run started
        structure
          suite "RetrySpec", class "samples.RetrySpec"
            test "retries", label "- retries"
        suite "RetrySpec": SuiteStarting
        test "retries": TestStarting
        test "retries": TestFailed(message: "not yet")
        test "retries" execution 2: TestStarting
        test "retries" execution 2: InfoProvided(message: "second try")
        test "retries" execution 2: TestSucceeded
        suite "RetrySpec": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(eventLog)

      Then("only the failed execution is shown")
      tree shouldBe
        """[core.test]
          |  RetrySpec:
          |    - retries *** FAILED ***""".stripExpectedMargin
    }
  }

  Feature("The messages of an omitted node, or of a node kept as a header, are omitted") {

    Scenario("Under `c`, the info of a scope omitted with its only test is omitted") {
      Given("a run of StackSpec, whose scope when empty sends the info built and holds only the succeeded test has size 0")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the info built is omitted")
      lines should not contain "[info] built"
    }

    Scenario("Under `c`, the messages of a kept test are kept") {
      Given("a run of StackSpec, whose failed test pops sends an info, a markup, a note and an alert")
      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(stackSpecRun)

      Then("the test pops keeps every message under it")
      tree should include(
        """      - pops *** FAILED ***
          |        [info] checked
          |        [markup] popped
          |        [note] noted
          |        [alert] alerted""".stripExpectedMargin
      )
    }

    Scenario("Under `r`, the info and note of a pending scope kept as a header are omitted") {
      Given("a run of a suite whose pending scope A heap sends an info and a note, and holds the failed test shrinks")
      When("the library consolidates it into an output with `r`")
      val tree = treeUnder(PendingScopes)(heapSpecRun("""test "A heap shrinks": TestFailed(message: "too small")"""))

      Then("the scope's line is kept above the test, without the scope's info or note")
      tree shouldBe
        """[core.test]
          |  HeapSpec:
          |    A heap (pending)
          |      - shrinks *** FAILED ***""".stripExpectedMargin
    }
  }

  Feature("A node a filtering character names keeps its line as a header where a node beneath it is kept") {

    Scenario("Under `c`, a succeeded test that ran a suite keeps its line above that suite") {
      Given("a run of OuterSpec, whose test delegates runs InnerSuite, sends an info, then succeeds")
      val eventLog =
        """
        run started
        structure
          suite "OuterSpec", class "samples.OuterSpec"
            test "delegates", label "- delegates"
        suite "OuterSpec": SuiteStarting
        test "delegates": TestStarting
        structure under test "delegates"
          suite "InnerSuite", class "samples.InnerSuite"
            test "helps", label "- helps"
        test "helps": TestStarting
        test "helps": TestSucceeded
        test "delegates": InfoProvided(message: "delegated")
        test "delegates": TestSucceeded
        suite "OuterSpec": SuiteCompleted
        run ended completed
        """

      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(eventLog)

      Then("the test delegates keeps its line, without its info, above InnerSuite, whose succeeded test is omitted")
      tree shouldBe
        """[core.test]
          |  OuterSpec:
          |    - delegates
          |      InnerSuite:""".stripExpectedMargin
    }

    Scenario("Under `r` and `x`, a pending scope whose only test is ignored is omitted") {
      Given("a run of a suite whose pending scope A heap holds only the ignored test shrinks")
      When("the library consolidates it into an output with `r` and `x`")
      val tree = treeUnder(PendingScopes, IgnoredTests)(heapSpecRun("""test "A heap shrinks": TestIgnored"""))

      Then("neither the scope nor the test is shown")
      tree shouldBe
        """[core.test]
          |  HeapSpec:""".stripExpectedMargin
    }
  }

  Feature("A scope whose child scopes and tests are all omitted is omitted, at any depth, whatever its own outcome") {

    Scenario("Under `c`, nested scopes whose one test succeeded are omitted, and a scope with a test left is kept") {
      Given("a run of StackSpec, whose scope A set holds the scope when empty, which holds only the succeeded test has size 0")
      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(stackSpecRun)

      Then("A set and when empty are omitted, A stack is kept, and the pending scope A queue, which has no children, is kept")
      tree shouldBe
        """[core.test]
          |  StackSpec:
          |    A stack
          |      - pops *** FAILED ***
          |        [info] checked
          |        [markup] popped
          |        [note] noted
          |        [alert] alerted
          |      - peeks !!! IGNORED !!!
          |      - clears (pending)
          |    A queue (pending)""".stripExpectedMargin
    }

    Scenario("Under `c`, a pending scope whose one test succeeded is omitted") {
      Given("a run of a suite whose pending scope A heap holds only the succeeded test shrinks")
      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(heapSpecRun("""test "A heap shrinks": TestSucceeded"""))

      Then("the scope is omitted")
      tree shouldBe
        """[core.test]
          |  HeapSpec:""".stripExpectedMargin
    }

    Scenario("Under `c`, an aborted scope whose tests all succeeded is omitted") {
      Given("a run that aborted while the scope A repo was open, after its one test succeeded")
      val eventLog =
        """
        run started
        structure
          suite "RepoSpec", class "samples.RepoSpec"
            scope "A repo", label "A repo"
              test "A repo reads", label "- reads"
        suite "RepoSpec": SuiteStarting
        scope "A repo": ScopeOpened
        test "A repo reads": TestStarting
        test "A repo reads": TestSucceeded
        run: RunAborted(message: "out of memory")
        run ended aborted
        """

      When("the library consolidates it into an output without filtering characters and into one with `c`")
      val unfilteredLines = linesUnder()(eventLog)
      val lines = linesUnder(SucceededTests)(eventLog)

      Then("the output without filtering characters shows the aborted scope")
      unfilteredLines should contain("A repo *** ABORTED ***")
      And("the output with `c` omits the aborted scope, and keeps its suite")
      lines should contain("RepoSpec:")
      lines.filter(_.startsWith("A repo")) shouldBe empty
    }
  }

  Feature("Filtering characters never omit a module, a run or a suite, and leave the collapse of an aborted node") {

    Scenario("Under `c`, a stopped run's module, run and suite holding only a succeeded test are kept") {
      Given("a run that stopped, whose one suite holds only a succeeded test")
      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(stoppedRun)

      Then("the module, run and suite lines are kept")
      tree shouldBe
        """[core.test]
          |  Run 1:
          |    CalculatorSuite:
          |    *** RUN STOPPED ***""".stripExpectedMargin
    }

    Scenario("Under every filtering character, a collapsed scope keeps its line and its count of what did not run") {
      Given("a run of a suite that aborted while its scope A repo was open, whose test never started, after the scope sent an info and a note")
      val eventLog =
        """
        run started
        structure
          suite "PartlyRunSpec", class "samples.PartlyRunSpec"
            test "ran", label "- ran"
            scope "A repo", label "A repo"
              test "read", label "- should read"
        suite "PartlyRunSpec": SuiteStarting
        test "ran": TestStarting
        test "ran": TestSucceeded
        scope "A repo": ScopeOpened
        scope "A repo": InfoProvided(message: "connecting")
        scope "A repo": NoteProvided(message: "connected")
        suite "PartlyRunSpec": SuiteAborted(throwable: java.lang.RuntimeException "database unreachable")
        run ended completed
        """

      When("the library consolidates it into an output with every filtering character")
      val tree = treeUnder(FilteringCharacter.values.toSeq*)(eventLog)

      Then("the succeeded test and the info are omitted, and the scope keeps its line, its note and its count line")
      tree shouldBe
        """[core.test]
          |  PartlyRunSpec:
          |    A repo *** ABORTED ***
          |      [note] connected
          |      (1 test not run)
          |    samples.PartlyRunSpec *** ABORTED ***
          |      java.lang.RuntimeException: database unreachable
          |        ...""".stripExpectedMargin
    }
  }

  Feature("Filtering characters omit lines, never counts") {

    Scenario("The summary line is the same with and without filtering characters") {
      Given("a run of StackSpec")
      When("the library consolidates it into an output with every filtering character and into one with none")
      val filteredOutput = outputUnder(FilteringCharacter.values.toSeq*)(stackSpecRun)
      val unfilteredOutput = outputUnder()(stackSpecRun)

      Then("both end with the same summary line")
      filteredOutput.colourMarkedOutput.summaryLine shouldBe unfilteredOutput.colourMarkedOutput.summaryLine
    }
  }

  Feature("Filtering characters apply only to the output they are given with") {

    Scenario("`c` on one human-readable output leaves the other human-readable output and the JSON output unchanged") {
      Given("an output with `c`, an output without filtering characters and a JSON output")
      val withC = new OutputSink
      val withoutFiltering = new OutputSink
      val json = new JsonSink
      val consolidation = Consolidation.start(Vector(filtered(withC, SucceededTests), filtered(withoutFiltering)), jsonSink = Some(json))

      When("the library consolidates a run of StackSpec into all three")
      consolidation.addRunOf(TestRunPart.Events(stackSpecRun))
      consolidation.end()

      Then("only the output with `c` omits the succeeded test pushes")
      withC.linesWithoutSummaryLine.map(_.trim) should not contain "- pushes"
      withoutFiltering.linesWithoutSummaryLine.map(_.trim) should contain("- pushes")
      And("the JSON output holds the succeeded test pushes")
      json.nodes(NodeKind.Test, "A stack pushes") should not be empty
    }
  }
}

private object HumanReadableFilteringSpec {

  val stackSpecRun: String =
    """
    run started
    structure
      suite "StackSpec", class "samples.StackSpec"
        scope "A stack", label "A stack"
          test "A stack pushes", label "- pushes"
          test "A stack pops", label "- pops"
          test "A stack peeks", label "- peeks"
          test "A stack clears", label "- clears"
        scope "A set", label "A set"
          scope "A set when empty", label "when empty"
            test "A set when empty has size 0", label "- has size 0"
        scope "A queue", label "A queue"
    suite "StackSpec": SuiteStarting
    scope "A stack": ScopeOpened
    test "A stack pushes": TestStarting
    test "A stack pushes": NoteProvided(message: "pushed")
    test "A stack pushes": TestSucceeded
    test "A stack pops": TestStarting
    test "A stack pops": InfoProvided(message: "checked")
    test "A stack pops": MarkupProvided(text: "popped")
    test "A stack pops": NoteProvided(message: "noted")
    test "A stack pops": AlertProvided(message: "alerted")
    test "A stack pops": TestFailed(message: "the stack is empty")
    test "A stack peeks": TestIgnored
    test "A stack clears": TestStarting
    test "A stack clears": TestPending
    scope "A stack": ScopeClosed
    scope "A set": ScopeOpened
    scope "A set when empty": ScopeOpened
    scope "A set when empty": InfoProvided(message: "built")
    test "A set when empty has size 0": TestStarting
    test "A set when empty has size 0": TestSucceeded
    scope "A set when empty": ScopeClosed
    scope "A set": ScopeClosed
    scope "A queue": ScopePending
    suite "StackSpec": SuiteCompleted
    run ended completed
    """

  def heapSpecRun(testEnding: String): String =
    s"""
    run started
    structure
      suite "HeapSpec", class "samples.HeapSpec"
        scope "A heap", label "A heap"
          test "A heap shrinks", label "- shrinks"
    suite "HeapSpec": SuiteStarting
    scope "A heap": ScopeOpened
    scope "A heap": InfoProvided(message: "heaped")
    scope "A heap": NoteProvided(message: "piled")
    test "A heap shrinks": TestStarting
    $testEnding
    scope "A heap": ScopePending
    suite "HeapSpec": SuiteCompleted
    run ended completed
    """

  val stoppedRun: String =
    """
    run started
    structure
      suite "CalculatorSuite", class "samples.CalculatorSuite"
        test "adds", label "- adds"
    suite "CalculatorSuite": SuiteStarting
    test "adds": TestStarting
    test "adds": TestSucceeded
    suite "CalculatorSuite": SuiteCompleted
    run: RunStopped
    run ended stopped
    """

  val stoppedRunWithMessages: String =
    """
    run started
    structure
      suite "CalculatorSuite", class "samples.CalculatorSuite"
        test "adds", label "- adds"
    suite "CalculatorSuite": SuiteStarting
    test "adds": TestStarting
    test "adds": TestSucceeded
    suite "CalculatorSuite": SuiteCompleted
    run: InfoProvided(message: "discovered 1 suite")
    run: MarkupProvided(text: "*all added*")
    run: NoteProvided(message: "using 4 threads")
    run: AlertProvided(message: "running slowly")
    run: RunStopped
    run ended stopped
    """
}
