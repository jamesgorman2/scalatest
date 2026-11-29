package org.scalatest.consolidation

import org.scalatest.Assertion
import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableFilteringSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  import FilteringCharacter.*
  import HumanReadableFilteringSpec.*

  private val withoutColour: Vector[FormattingCharacter] = Vector(FormattingCharacter.WithoutColour)

  private def outputUnder(filteringCharacters: FilteringCharacter*)(eventLog: TestRunPart): OutputSink =
    outputAfter(withoutColour, filteringCharacters = filteringCharacters)(_.addRunOf(eventLog))

  private def treeUnder(filteringCharacters: FilteringCharacter*)(eventLog: TestRunPart): String =
    outputUnder(filteringCharacters*)(eventLog).linesWithoutSummaryLine.mkString("\n")

  private def linesUnder(filteringCharacters: FilteringCharacter*)(eventLog: TestRunPart): Vector[String] =
    outputUnder(filteringCharacters*)(eventLog).linesWithoutSummaryLine.map(_.trim)

  private def theLines(lines: Seq[String]): String = lines.map(line => s"`$line`").mkString(", ")

  private val everyFilteringCharacter: Seq[FilteringCharacter] = FilteringCharacter.values.toSeq

  private val failedPops = "- pops *** FAILED ***"

  private val stackSpecTests = Vector("- pushes", failedPops, "- peeks !!! IGNORED !!!", "- clears (pending)", "- has size 0")

  private val stackSpecNodes: String =
    Vector(
      "| node                  | outcome   | messages                                               |",
      "| scope A stack         |           |                                                        |",
      "|   test pushes         | succeeded | note pushed                                            |",
      "|   test pops           | failed    | info checked, markup popped, note noted, alert alerted |",
      "|   test peeks          | ignored   |                                                        |",
      "|   test clears         | pending   |                                                        |",
      "| scope A set           |           |                                                        |",
      "|   scope when empty    |           | info built                                             |",
      "|     test has size 0   | succeeded |                                                        |",
      "| scope A queue         | pending   |                                                        |"
    ).mkString("\n")

  private def andTheFailedTestPopsIsKept(lines: Vector[String]): Assertion = {
    And(s"the failed test pops is kept, as `$failedPops`")
    lines should contain(failedPops)
  }

  private final case class ExampleRun(context: Vector[String], eventLog: TestRunPart, line: String) {
    def givenContext(): Unit = {
      Given(context.head)
      context.tail.foreach(And(_))
    }
  }

  private final case class RunMessage(character: FilteringCharacter, kind: MessageKind, text: String) {
    val example: ExampleRun = ExampleRun(Vector(s"a run that sent the ${kind.word} $text outside any suite"), runWithMessages, s"[${kind.word}] $text")
  }

  private val runMessages =
    Vector(RunMessage(InfoMessages, MessageKind.Info, "discovered 1 suite"), RunMessage(MarkupMessages, MessageKind.Markup, "*all added*"))

  private val suiteInfo =
    ExampleRun(Vector("a run of CalculatorSuite, which sent the info warming up outside its test"), calculatorSuiteRun(warmingUp), "[info] warming up")

  private val collapsedScopeInfo = ExampleRun(
    Vector("a run of PartlyRunSpec, whose suite aborted while its scope A repo was open", "the scope A repo sent the info connecting"),
    partlyRunSpecRun(connecting),
    "[info] connecting"
  )

  private val pendingScopeInfo = ExampleRun(
    Vector("a run of HeapSpec, whose pending scope A heap holds only the failed test shrinks", "the scope A heap sent the info heaped"),
    heapSpecRun(shrinksFails, heaped),
    "[info] heaped"
  )

  private val succeededTestNote = ExampleRun(
    Vector("a run of OuterSpec, whose test delegates ran the suite InnerSuite", "the test delegates sent the note delegated", "the test delegates succeeded"),
    outerSpecRun(delegated),
    "[note] delegated"
  )

  private val pendingScopeOfSucceededTest =
    ExampleRun(Vector("a run of HeapSpec, whose pending scope A heap holds only the succeeded test shrinks"), heapSpecRun(shrinksSucceeds), "A heap (pending)")

  private val pendingScopeOfIgnoredTest =
    ExampleRun(Vector("a run of HeapSpec, whose pending scope A heap holds only the ignored test shrinks"), heapSpecRun(shrinksIgnored), "A heap (pending)")

  private val abortedScopeOfSucceededTest = ExampleRun(
    Vector("a run of RepoSpec, whose scope A repo holds only the succeeded test reads", "the run aborted while the scope A repo was open"),
    repoSpecRun,
    "A repo *** ABORTED ***"
  )

  private val retriedTest = ExampleRun(
    Vector("a run of RetrySpec, whose test retries failed on its first execution", "the test retries succeeded on its second execution"),
    retrySpecRun,
    "- retries"
  )

  private final case class ShownLine(subject: String, example: ExampleRun)

  private val linesFilteringCharactersOmit = runMessages.map(message => ShownLine(s"a run's own ${message.kind.word}", message.example)) ++ Vector(
    ShownLine("a suite's info", suiteInfo),
    ShownLine("a collapsed scope's info", collapsedScopeInfo),
    ShownLine("a pending scope's info", pendingScopeInfo),
    ShownLine("a succeeded test's note", succeededTestNote),
    ShownLine("a pending scope whose one test succeeded", pendingScopeOfSucceededTest),
    ShownLine("a pending scope whose only test is ignored", pendingScopeOfIgnoredTest),
    ShownLine("an aborted scope whose tests all succeeded", abortedScopeOfSucceededTest),
    ShownLine("a succeeded execution of a test", retriedTest)
  )

  private final case class OmittedTest(filteringCharacter: FilteringCharacter, outcome: String, test: String, line: String)

  private val omittedTests = Vector(
    OmittedTest(IgnoredTests, "ignored", "peeks", "- peeks !!! IGNORED !!!"),
    OmittedTest(PendingTests, "pending", "clears", "- clears (pending)")
  )

  private final case class OmittedMessage(filteringCharacter: FilteringCharacter, subject: String, example: ExampleRun)

  private val omittedMessages = runMessages.map(message => OmittedMessage(message.character, s"a run's own ${message.kind.word}", message.example)) ++ Vector(
    OmittedMessage(InfoMessages, "a suite's info", suiteInfo),
    OmittedMessage(InfoMessages, "the info of a collapsed scope", collapsedScopeInfo)
  )

  private final case class KeptMessage(kind: MessageKind, text: String) {
    def line: String = s"[${kind.word}] $text"
  }

  private val messagesNoFilteringCharacterNames = Vector(KeptMessage(MessageKind.Note, "noted"), KeptMessage(MessageKind.Alert, "alerted"))

  Feature("Each filtering character omits the lines of what it names") {

    Scenario("Without a filtering character, every line is shown") {
      Given(s"a run of StackSpec, with these scopes, tests and messages:\n$stackSpecNodes")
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

    for (shown <- linesFilteringCharactersOmit) {
      Scenario(s"Without a filtering character, ${shown.subject} is shown") {
        shown.example.givenContext()
        When("the library consolidates it into an output without filtering characters")
        val lines = linesUnder()(shown.example.eventLog)

        Then(s"the line `${shown.example.line}` is shown")
        lines should contain(shown.example.line)
      }
    }

    Scenario("`c` omits each succeeded test") {
      Given("a run of StackSpec, whose tests pushes and has size 0 succeeded")
      And("the test pops failed")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the succeeded tests pushes and has size 0 are omitted")
      lines should contain noneOf ("- pushes", "- has size 0")
      andTheFailedTestPopsIsKept(lines)
    }

    for (omitted <- omittedTests) {
      Scenario(s"`${omitted.filteringCharacter.character}` omits each ${omitted.outcome} test") {
        Given(s"a run of StackSpec, whose test ${omitted.test} is ${omitted.outcome}")
        When(s"the library consolidates it into an output with `${omitted.filteringCharacter.character}`")
        val lines = linesUnder(omitted.filteringCharacter)(stackSpecRun)

        Then(s"the ${omitted.outcome} test ${omitted.test} is omitted")
        lines should not contain omitted.line
        val otherTests = stackSpecTests.filterNot(_ == omitted.line)
        And(s"every other test is kept, as the lines ${theLines(otherTests)}")
        lines should contain allElementsOf otherTests
      }
    }

    Scenario("`e` keeps a pending scope holding no test") {
      Given("a run of StackSpec, whose pending scope A queue holds no test")
      When("the library consolidates it into an output with `e`")
      val lines = linesUnder(PendingTests)(stackSpecRun)

      Then("the pending scope A queue is kept")
      lines should contain("A queue (pending)")
    }

    Scenario("`o` omits each info message") {
      Given("a run of StackSpec, whose failed test pops sent the info checked")
      And("the scope when empty sent the info built")
      When("the library consolidates it into an output with `o`")
      val lines = linesUnder(InfoMessages)(stackSpecRun)

      Then("neither the info checked nor the info built is shown")
      lines should contain noneOf ("[info] checked", "[info] built")
      andTheFailedTestPopsIsKept(lines)
    }

    for (kept <- messagesNoFilteringCharacterNames) {
      Scenario(s"Under all filtering characters, a kept test's ${kept.kind.word} is kept") {
        Given(s"a run of StackSpec, whose failed test pops sent the ${kept.kind.word} ${kept.text}")
        When("the library consolidates it into an output with all filtering characters")
        val lines = linesUnder(everyFilteringCharacter*)(stackSpecRun)

        Then(s"the ${kept.kind.word} ${kept.text} is kept")
        lines should contain(kept.line)
      }
    }

    Scenario("`m` omits each markup message") {
      Given("a run of StackSpec, whose failed test pops sent the markup popped")
      When("the library consolidates it into an output with `m`")
      val lines = linesUnder(MarkupMessages)(stackSpecRun)

      Then("the markup popped is omitted")
      lines should not contain "[markup] popped"
      andTheFailedTestPopsIsKept(lines)
    }

    Scenario("`m` keeps each info message") {
      Given("a run of StackSpec, whose failed test pops sent the info checked")
      When("the library consolidates it into an output with `m`")
      val lines = linesUnder(MarkupMessages)(stackSpecRun)

      Then("the info checked is kept")
      lines should contain("[info] checked")
    }

    Scenario("`r` omits each pending scope") {
      Given("a run of StackSpec, whose scope A queue is pending")
      And("the test clears is pending")
      When("the library consolidates it into an output with `r`")
      val lines = linesUnder(PendingScopes)(stackSpecRun)

      Then("the pending scope A queue is omitted")
      lines should not contain "A queue (pending)"
      And(s"every test is kept, as the lines ${theLines(stackSpecTests)}")
      lines should contain allElementsOf stackSpecTests
    }

    Scenario("Two filtering characters each omit the lines of what they name") {
      Given("a run of StackSpec, whose test pushes succeeded")
      And("the test peeks was ignored")
      When("the library consolidates it into an output with `c` and `x`")
      val lines = linesUnder(SucceededTests, IgnoredTests)(stackSpecRun)

      Then("the succeeded test pushes is omitted")
      lines should not contain "- pushes"
      And("the ignored test peeks is omitted")
      lines should not contain "- peeks !!! IGNORED !!!"
    }

    for (omitted <- omittedMessages) {
      Scenario(s"`${omitted.filteringCharacter.character}` omits ${omitted.subject}") {
        omitted.example.givenContext()
        When(s"the library consolidates it into an output with `${omitted.filteringCharacter.character}`")
        val lines = linesUnder(omitted.filteringCharacter)(omitted.example.eventLog)

        Then(s"the line `${omitted.example.line}` is omitted")
        lines should not contain omitted.example.line
      }
    }

    Scenario("`c` omits only the succeeded executions of a test") {
      retriedTest.givenContext()
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(retriedTest.eventLog)

      Then("the only line of retries is `- retries *** FAILED ***`")
      lines.filter(_.startsWith("- retries")) shouldBe Vector("- retries *** FAILED ***")
    }
  }

  Feature("The messages of an omitted node, or of a node kept as a header, are omitted") {

    Scenario("Under `c`, the note of an omitted test is omitted") {
      Given("a run of StackSpec, whose succeeded test pushes sent the note pushed")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the note pushed is omitted")
      lines should not contain "[note] pushed"
    }

    Scenario("Under `c`, the info of an omitted scope is omitted") {
      Given("a run of StackSpec, whose scope when empty sent the info built")
      And("the scope when empty holds only the succeeded test has size 0")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the info built is omitted")
      lines should not contain "[info] built"
    }

    Scenario("Under `c`, the messages of a kept test are kept") {
      Given("a run of StackSpec, whose failed test pops sent the info checked, the markup popped, the note noted and the alert alerted")
      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(stackSpecRun)

      Then("the four messages are shown under the line of pops")
      tree should include(
        """      - pops *** FAILED ***
          |        [info] checked
          |        [markup] popped
          |        [note] noted
          |        [alert] alerted""".stripExpectedMargin
      )
    }

    Scenario("Under `r`, the info of a pending scope kept as a header is omitted") {
      pendingScopeInfo.givenContext()
      When("the library consolidates it into an output with `r`")
      val lines = linesUnder(PendingScopes)(pendingScopeInfo.eventLog)

      Then("the info heaped is omitted")
      lines should not contain pendingScopeInfo.line
    }

    Scenario("Under `c`, the note of a succeeded test kept as a header is omitted") {
      succeededTestNote.givenContext()
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(succeededTestNote.eventLog)

      Then("the note delegated is omitted")
      lines should not contain succeededTestNote.line
    }
  }

  Feature("A node a filtering character names keeps its line as a header where a node beneath it is kept") {

    Scenario("Under `r`, a pending scope holding a failed test keeps its line above that test") {
      Given("a run of HeapSpec, whose pending scope A heap holds only the failed test shrinks")
      When("the library consolidates it into an output with `r`")
      val tree = treeUnder(PendingScopes)(heapSpecRun(shrinksFails))

      Then("the line of the test shrinks sits under the line of the scope A heap")
      tree should include(
        """    A heap (pending)
          |      - shrinks *** FAILED ***""".stripExpectedMargin
      )
    }

    Scenario("Under `c`, a succeeded test that ran a suite keeps its line above that suite") {
      Given("a run of OuterSpec, whose test delegates ran the suite InnerSuite")
      And("the test delegates succeeded")
      When("the library consolidates it into an output with `c`")
      val tree = treeUnder(SucceededTests)(outerSpecRun())

      Then("the line of InnerSuite sits under the line of the test delegates")
      tree should include(
        """    - delegates
          |      InnerSuite:""".stripExpectedMargin
      )
    }

    Scenario("Under `rx`, a pending scope whose only test is ignored is omitted") {
      pendingScopeOfIgnoredTest.givenContext()
      When("the library consolidates it into an output with `r` and `x`")
      val lines = linesUnder(PendingScopes, IgnoredTests)(pendingScopeOfIgnoredTest.eventLog)

      Then("the scope A heap is omitted")
      lines should not contain pendingScopeOfIgnoredTest.line
    }
  }

  Feature("A scope is omitted, at any depth, where filtering characters omit all of its child scopes and tests, whatever its own outcome") {

    Scenario("Under `c`, nested scopes whose one test succeeded are omitted") {
      Given("a run of StackSpec, whose scope A set holds only the scope when empty")
      And("the scope when empty holds only the succeeded test has size 0")
      And("the scope when empty sent the info built")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the scopes A set and when empty are omitted")
      lines should contain noneOf ("A set", "when empty")
    }

    Scenario("Under `c`, a scope with a test left is kept") {
      Given("a run of StackSpec, whose scope A stack holds the failed test pops")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the scope A stack is kept")
      lines should contain("A stack")
    }

    Scenario("Under `c`, a scope with no children is kept") {
      Given("a run of StackSpec, whose pending scope A queue holds no test")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the scope A queue is kept")
      lines should contain("A queue (pending)")
    }

    Scenario("Under `c`, a pending scope whose one test succeeded is omitted") {
      pendingScopeOfSucceededTest.givenContext()
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(pendingScopeOfSucceededTest.eventLog)

      Then("the scope A heap is omitted")
      lines should not contain pendingScopeOfSucceededTest.line
    }

    Scenario("Under `c`, an aborted scope whose tests all succeeded is omitted") {
      abortedScopeOfSucceededTest.givenContext()
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(abortedScopeOfSucceededTest.eventLog)

      Then("the aborted scope A repo is omitted")
      lines.filter(_.startsWith("A repo")) shouldBe empty
    }
  }

  Feature("Filtering characters never omit a module, a run or a suite") {

    for (line <- Vector("[core.test]", "Run 1:", "CalculatorSuite:")) {
      Scenario(s"Under `c`, the line `$line` of a node holding only a succeeded test is kept") {
        Given("a run that stopped, whose one suite CalculatorSuite holds only the succeeded test adds")
        When("the library consolidates it into an output with `c`")
        val lines = linesUnder(SucceededTests)(stoppedRun)

        Then(s"the line `$line` is kept")
        lines should contain(line)
      }
    }
  }

  Feature("Filtering characters leave a collapsed scope's count of what did not run") {

    Scenario("Under all filtering characters, a collapsed scope keeps its count of what did not run") {
      Given("a run of PartlyRunSpec, whose suite aborted while its scope A repo was open")
      And("the test read in the scope A repo never started")
      When("the library consolidates it into an output with all filtering characters")
      val tree = treeUnder(everyFilteringCharacter*)(partlyRunSpecRun())

      Then("the line `(1 test not run)` sits under the line `A repo *** ABORTED ***`")
      tree should include(
        """    A repo *** ABORTED ***
          |      (1 test not run)""".stripExpectedMargin
      )
    }
  }

  Feature("Filtering characters omit lines, never counts") {

    Scenario("Under all filtering characters, the summary line counts every suite and test") {
      Given("a run of StackSpec, with 2 succeeded, 1 failed, 1 ignored and 1 pending test")
      When("the library consolidates it into an output with all filtering characters")
      val output = outputUnder(everyFilteringCharacter*)(stackSpecRun)

      Then("the summary line counts 1 completed suite, 2 succeeded, 1 failed, 1 ignored and 1 pending test")
      output.colourMarkedOutput.plainSummaryLine shouldBe
        "Suites: 1 of 1 completed, 0 aborted. Tests: 4 of 4 run: succeeded 2, failed 1, canceled 0, ignored 1, pending 1"
    }
  }

  Feature("Each output's filtering characters apply to that output alone") {

    Scenario("`c` on one of two human-readable outputs applies to that output alone") {
      Given("an output with `c`")
      val withC = new OutputSink
      And("an output without filtering characters")
      val withoutFiltering = new OutputSink
      val consolidation =
        Consolidation.start(Vector(withC.withCharacters(withoutColour, Vector(SucceededTests)), withoutFiltering.withCharacters(withoutColour, Vector.empty)))

      When("the library consolidates a run of StackSpec into both")
      consolidation.addRunOf(stackSpecRun)
      consolidation.end()

      Then("the output without filtering characters holds the lines it holds when consolidated alone")
      withoutFiltering.lines shouldBe outputUnder()(stackSpecRun).lines
      And("the output with `c` holds the lines it holds when consolidated alone")
      withC.lines shouldBe outputUnder(SucceededTests)(stackSpecRun).lines
    }

    Scenario("`c` on a human-readable output leaves the JSON output unchanged") {
      Given("an output with `c`")
      val withC = new OutputSink
      And("a JSON output")
      val json = new JsonSink
      val consolidation =
        Consolidation.start(Vector(withC.withCharacters(withoutColour, Vector(SucceededTests))), jsonSinks = Vector(json), moduleSelectors = Vector(moduleSelectedAsItself))

      When("the library consolidates a run of StackSpec into both")
      consolidation.addRunOf(stackSpecRun)
      consolidation.end()

      Then("the JSON output is the one written when it is consolidated alone")
      json.text shouldBe jsonOutputOfRun(stackSpecRun).text
    }
  }
}

private object HumanReadableFilteringSpec {

  val stackSpecRun: TestRunPart = TestRunPart.Events(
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
  )

  val shrinksFails: String = """test "A heap shrinks": TestFailed(message: "too small")"""

  val shrinksSucceeds: String = """test "A heap shrinks": TestSucceeded"""

  val shrinksIgnored: String = """test "A heap shrinks": TestIgnored"""

  val heaped: String = """scope "A heap": InfoProvided(message: "heaped")"""

  def heapSpecRun(testEnding: String, scopeMessages: String = ""): TestRunPart =
    TestRunPart.Events(
      s"""
      run started
      structure
        suite "HeapSpec", class "samples.HeapSpec"
          scope "A heap", label "A heap"
            test "A heap shrinks", label "- shrinks"
      suite "HeapSpec": SuiteStarting
      scope "A heap": ScopeOpened
      $scopeMessages
      test "A heap shrinks": TestStarting
      $testEnding
      scope "A heap": ScopePending
      suite "HeapSpec": SuiteCompleted
      run ended completed
      """
    )

  val connecting: String = """scope "A repo": InfoProvided(message: "connecting")"""

  def partlyRunSpecRun(scopeMessages: String = ""): TestRunPart =
    TestRunPart.Events(
      s"""
      run started
      structure
        suite "PartlyRunSpec", class "samples.PartlyRunSpec"
          scope "A repo", label "A repo"
            test "read", label "- should read"
      suite "PartlyRunSpec": SuiteStarting
      scope "A repo": ScopeOpened
      $scopeMessages
      suite "PartlyRunSpec": SuiteAborted(throwable: java.lang.RuntimeException "database unreachable")
      run ended completed
      """
    )

  val delegated: String = """test "delegates": NoteProvided(message: "delegated")"""

  def outerSpecRun(testMessages: String = ""): TestRunPart =
    TestRunPart.Events(
      s"""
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
      $testMessages
      test "delegates": TestSucceeded
      suite "OuterSpec": SuiteCompleted
      run ended completed
      """
    )

  val repoSpecRun: TestRunPart = TestRunPart.Events(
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
  )

  val retrySpecRun: TestRunPart = TestRunPart.Events(
    """
    run started
    structure
      suite "RetrySpec", class "samples.RetrySpec"
        test "retries", label "- retries"
    suite "RetrySpec": SuiteStarting
    test "retries": TestStarting
    test "retries": TestFailed(message: "not yet")
    test "retries" execution 2: TestStarting
    test "retries" execution 2: TestSucceeded
    suite "RetrySpec": SuiteCompleted
    run ended completed
    """
  )

  val warmingUp: String = """suite "CalculatorSuite": InfoProvided(message: "warming up")"""

  def calculatorSuiteRun(suiteMessages: String = "", runEnding: String = "run ended completed"): TestRunPart =
    TestRunPart.Events(
      s"""
      run started
      structure
        suite "CalculatorSuite", class "samples.CalculatorSuite"
          test "adds", label "- adds"
      suite "CalculatorSuite": SuiteStarting
      $suiteMessages
      test "adds": TestStarting
      test "adds": TestSucceeded
      suite "CalculatorSuite": SuiteCompleted
      $runEnding
      """
    )

  private def calculatorSuiteRunEndingWith(endingLines: String*): TestRunPart =
    calculatorSuiteRun(runEnding = endingLines.mkString("\n      "))

  val stoppedRun: TestRunPart = calculatorSuiteRunEndingWith("run: RunStopped", "run ended stopped")

  val runWithMessages: TestRunPart =
    calculatorSuiteRunEndingWith("""run: InfoProvided(message: "discovered 1 suite")""", """run: MarkupProvided(text: "*all added*")""", "run ended completed")
}
