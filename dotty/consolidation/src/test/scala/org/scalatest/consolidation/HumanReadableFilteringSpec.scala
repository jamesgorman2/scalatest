package org.scalatest.consolidation

import org.scalatest.Assertion
import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableFilteringSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  import FilteringCharacter.*
  import HumanReadableFilteringSpec.*

  private val withoutColour: Vector[FormattingCharacter] = Vector(FormattingCharacter.WithoutColour)

  private def outputUnder(filteringCharacters: FilteringCharacter*)(run: AssembledRun): ColourMarkedOutput = {
    val root = consolidatedRoot(Vector(consolidatedModule(Vector(run))))
    ColourMarkedOutput(new HumanReadableOutput(root, showsDurations = false, filteringCharacters.toSet).lines.toVector.map(_.rendered(coloured = false)))
  }

  private def treeUnder(filteringCharacters: FilteringCharacter*)(run: AssembledRun): String = outputUnder(filteringCharacters*)(run).tree

  private def linesUnder(filteringCharacters: FilteringCharacter*)(run: AssembledRun): Vector[String] =
    outputUnder(filteringCharacters*)(run).treeLines.map(_.trim)

  private def linesConsolidatedUnder(filteringCharacters: FilteringCharacter*)(eventLog: TestRunPart): Vector[String] =
    outputAfter(withoutColour, filteringCharacters = filteringCharacters)(_.addRunOf(eventLog)).lines

  private def theLines(lines: Seq[String]): String = lines.map(line => s"`$line`").mkString(", ")

  private val everyFilteringCharacter: Seq[FilteringCharacter] = FilteringCharacter.values.toSeq

  private def info(text: String): ProvidedMessage = providedMessage(s"""InfoProvided(message: "$text")""")

  private def markup(text: String): ProvidedMessage = providedMessage(s"""MarkupProvided(text: "$text")""")

  private def note(text: String): ProvidedMessage = providedMessage(s"""NoteProvided(message: "$text")""")

  private def alert(text: String): ProvidedMessage = providedMessage(s"""AlertProvided(message: "$text")""")

  private def runHolding(suite: BuiltNode.Suite, outcome: RunOutcome = RunOutcome.Completed, output: Vector[RunOutput] = Vector.empty): AssembledRun =
    assembledRun(assembledEventStream(Vector(suite), outcome = Some(outcome)), output = output)

  private val ignored: BuiltExecution = BuiltExecution.neverStartedAs(NodeOutcome.Ignored)

  private val pending: BuiltExecution = BuiltExecution.endedAs(NodeOutcome.Pending)

  private val aborted: BuiltExecution = BuiltExecution.endedAs(NodeOutcome.Aborted)

  private val stackSpecRun: AssembledRun = runHolding(
    suiteNode("StackSpec")(
      scopeNode("A stack")(
        testNode("pushes", BuiltExecution.succeeded.withMessages(note("pushed"))),
        testNode("pops", endedByFailure("""TestFailed(message: "the stack is empty")""").withMessages(info("checked"), markup("popped"), note("noted"), alert("alerted"))),
        testNode("peeks", ignored),
        testNode("clears", pending)
      ),
      scopeNode("A set")(scopeNode("when empty", BuiltExecution().withMessages(info("built")))(testNode("has size 0", BuiltExecution.succeeded))),
      scopeNode("A queue", pending)()
    )
  )

  private val shrinksFails: BuiltExecution = endedByFailure("""TestFailed(message: "too small")""")

  private def heapSpecRun(shrinks: BuiltExecution, scopeMessages: ProvidedMessage*): AssembledRun =
    runHolding(suiteNode("HeapSpec")(scopeNode("A heap", pending.withMessages(scopeMessages*))(testNode("shrinks", shrinks))))

  private def partlyRunSpecRun(scopeMessages: ProvidedMessage*): AssembledRun =
    runHolding(
      suiteNode("PartlyRunSpec", abortedByRuntimeException("database unreachable"))(
        scopeNode("A repo", aborted.withMessages(scopeMessages*))(labelledTestNode("read", "- should read", BuiltExecution.notRun))
      )
    )

  private def outerSpecRun(delegatesMessages: ProvidedMessage*): AssembledRun =
    runHolding(
      suiteNode("OuterSpec")(
        testNodeRunning("delegates", BuiltExecution.succeeded.withMessages(delegatesMessages*))(suiteNode("InnerSuite")(testNode("helps", BuiltExecution.succeeded)))
      )
    )

  private val calculatorSuite: BuiltNode.Suite = suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.succeeded))

  private val stoppedRun: AssembledRun = runHolding(calculatorSuite, RunOutcome.Stopped)

  private val runWithMessages: AssembledRun =
    runHolding(
      calculatorSuite,
      output = Vector(runMessage("""InfoProvided(message: "discovered 1 suite")"""), runMessage("""MarkupProvided(text: "*all added*")"""))
    )

  private val failedPops = "- pops *** FAILED ***"

  private val stackSpecTests = Vector("- pushes", failedPops, "- peeks !!! IGNORED !!!", "- clears (pending)", "- has size 0")

  private val stackSpecNodes: String =
    DataTable.of("node", "outcome", "messages")(
      Vector("scope A stack", "", ""),
      Vector("  test pushes", "succeeded", "note pushed"),
      Vector("  test pops", "failed", "info checked, markup popped, note noted, alert alerted"),
      Vector("  test peeks", "ignored", ""),
      Vector("  test clears", "pending", ""),
      Vector("scope A set", "", ""),
      Vector("  scope when empty", "", "info built"),
      Vector("    test has size 0", "succeeded", ""),
      Vector("scope A queue", "pending", "")
    )

  private def andTheFailedTestPopsIsKept(lines: Vector[String]): Assertion = {
    And(s"the line of the failed test pops, `$failedPops`, is kept")
    lines should contain(failedPops)
  }

  private final case class ExampleRun(context: Vector[String], run: AssembledRun, line: String) {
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

  private val suiteInfo = ExampleRun(
    Vector("a run of CalculatorSuite, which sent the info warming up outside its test"),
    runHolding(suiteNode("CalculatorSuite", BuiltExecution().withMessages(info("warming up")))(testNode("adds", BuiltExecution.succeeded))),
    "[info] warming up"
  )

  private val collapsedScopeInfo = ExampleRun(
    Vector("a run of PartlyRunSpec, whose suite aborted while its scope A repo was open", "the scope A repo sent the info connecting"),
    partlyRunSpecRun(info("connecting")),
    "[info] connecting"
  )

  private val pendingScopeInfo = ExampleRun(
    Vector("a run of HeapSpec, whose pending scope A heap holds only the failed test shrinks", "the scope A heap sent the info heaped"),
    heapSpecRun(shrinksFails, info("heaped")),
    "[info] heaped"
  )

  private val succeededTestNote = ExampleRun(
    Vector("a run of OuterSpec, whose test delegates ran the suite InnerSuite", "the test delegates sent the note delegated", "the test delegates succeeded"),
    outerSpecRun(note("delegated")),
    "[note] delegated"
  )

  private val pendingScopeOfSucceededTest =
    ExampleRun(Vector("a run of HeapSpec, whose pending scope A heap holds only the succeeded test shrinks"), heapSpecRun(BuiltExecution.succeeded), "A heap (pending)")

  private val pendingScopeOfIgnoredTest =
    ExampleRun(Vector("a run of HeapSpec, whose pending scope A heap holds only the ignored test shrinks"), heapSpecRun(ignored), "A heap (pending)")

  private val abortedScopeOfSucceededTest = ExampleRun(
    Vector("a run of RepoSpec, whose scope A repo holds only the succeeded test reads", "the run aborted while the scope A repo was open"),
    runHolding(suiteNode("RepoSpec", aborted)(scopeNode("A repo", aborted)(testNode("reads", BuiltExecution.succeeded))), RunOutcome.Aborted),
    "A repo *** ABORTED ***"
  )

  private val retriedTest = ExampleRun(
    Vector("a run of RetrySpec, whose test retries failed on its first execution", "the test retries succeeded on its second execution"),
    runHolding(
      suiteNode("RetrySpec")(
        testNode("retries", endedByFailure("""TestFailed(message: "not yet")""")),
        testNode("retries", BuiltExecution.succeeded.copy(index = Some(ExecutionIndex(2))))
      )
    ),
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

  private val messagesOfPops: String =
    DataTable.of("kind", "message")(Vector("info", "checked"), Vector("markup", "popped"), Vector("note", "noted"), Vector("alert", "alerted"))

  private val messagesEveryFilteringCharacterKeeps = Vector(KeptMessage(MessageKind.Note, "noted"), KeptMessage(MessageKind.Alert, "alerted"))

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
        val lines = linesUnder()(shown.example.run)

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
        And(s"the line of every other test is kept: ${theLines(otherTests)}")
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

      Then("the info checked is omitted")
      shouldHoldALine(lines)
      lines should not contain "[info] checked"
      And("the info built is omitted")
      lines should not contain "[info] built"
    }

    for (kept <- messagesEveryFilteringCharacterKeeps) {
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
      And(s"the line of every test is kept: ${theLines(stackSpecTests)}")
      lines should contain allElementsOf stackSpecTests
    }

    Scenario("Two filtering characters each omit the lines of what they name") {
      Given("a run of StackSpec, whose test pushes succeeded")
      And("the test peeks was ignored")
      When("the library consolidates it into an output with `c` and `x`")
      val lines = linesUnder(SucceededTests, IgnoredTests)(stackSpecRun)

      Then("the succeeded test pushes is omitted")
      shouldHoldALine(lines)
      lines should not contain "- pushes"
      And("the ignored test peeks is omitted")
      lines should not contain "- peeks !!! IGNORED !!!"
    }

    for (omitted <- omittedMessages) {
      Scenario(s"`${omitted.filteringCharacter.character}` omits ${omitted.subject}") {
        omitted.example.givenContext()
        When(s"the library consolidates it into an output with `${omitted.filteringCharacter.character}`")
        val lines = linesUnder(omitted.filteringCharacter)(omitted.example.run)

        Then(s"the line `${omitted.example.line}` is omitted")
        shouldHoldALine(lines)
        lines should not contain omitted.example.line
      }
    }

    Scenario("`c` omits only the succeeded executions of a test") {
      retriedTest.givenContext()
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(retriedTest.run)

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
      shouldHoldALine(lines)
      lines should not contain "[note] pushed"
    }

    Scenario("Under `c`, the info of an omitted scope is omitted") {
      Given("a run of StackSpec, whose scope when empty sent the info built")
      And("the scope when empty holds only the succeeded test has size 0")
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(stackSpecRun)

      Then("the info built is omitted")
      shouldHoldALine(lines)
      lines should not contain "[info] built"
    }

    Scenario("Under `c`, the messages of a kept test are kept") {
      Given(s"a run of StackSpec, whose failed test pops sent these messages:\n$messagesOfPops")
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
      val lines = linesUnder(PendingScopes)(pendingScopeInfo.run)

      Then("the info heaped is omitted")
      shouldHoldALine(lines)
      lines should not contain pendingScopeInfo.line
    }

    Scenario("Under `c`, the note of a succeeded test kept as a header is omitted") {
      succeededTestNote.givenContext()
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(succeededTestNote.run)

      Then("the note delegated is omitted")
      shouldHoldALine(lines)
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
      val lines = linesUnder(PendingScopes, IgnoredTests)(pendingScopeOfIgnoredTest.run)

      Then("the scope A heap is omitted")
      shouldHoldALine(lines)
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
      shouldHoldALine(lines)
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
      val lines = linesUnder(SucceededTests)(pendingScopeOfSucceededTest.run)

      Then("the scope A heap is omitted")
      shouldHoldALine(lines)
      lines should not contain pendingScopeOfSucceededTest.line
    }

    Scenario("Under `c`, an aborted scope whose tests all succeeded is omitted") {
      abortedScopeOfSucceededTest.givenContext()
      When("the library consolidates it into an output with `c`")
      val lines = linesUnder(SucceededTests)(abortedScopeOfSucceededTest.run)

      Then("the aborted scope A repo is omitted")
      shouldHoldALine(lines)
      lines.filter(_.startsWith("A repo")) shouldBe empty
    }
  }

  Feature("Filtering characters never omit a module, a run or a suite") {

    for (line <- Vector("[core.test]", "Run 1:", "CalculatorSuite:")) {
      Scenario(s"Under `c`, the line `$line` of a node holding only a succeeded test is kept") {
        Given("a run of CalculatorSuite, which holds only the succeeded test adds")
        And("the run stopped")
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
      output.plainSummaryLine shouldBe
        "Suites: 1 of 1 completed, 0 aborted. Tests: 4 of 4 run: succeeded 2, failed 1, canceled 0, ignored 1, pending 1"
    }
  }

  Feature("Each output's filtering characters apply to that output alone") {

    Scenario("`c` on one of two human-readable outputs applies to that output alone") {
      Given("an output with `c`")
      val withC = new HumanReadableLines
      And("an output without filtering characters")
      val withoutFiltering = new HumanReadableLines

      When("the library consolidates a run of StackSpec into both")
      consolidateInto(Vector(withC.withCharacters(withoutColour, Vector(SucceededTests)), withoutFiltering.withCharacters(withoutColour, Vector.empty)))(
        _.addRunOf(stackSpecEventLog)
      )

      Then("the output without filtering characters holds the lines it holds when consolidated alone")
      withoutFiltering.lines shouldBe linesConsolidatedUnder()(stackSpecEventLog)
      And("the output with `c` holds the lines it holds when consolidated alone")
      withC.lines shouldBe linesConsolidatedUnder(SucceededTests)(stackSpecEventLog)
    }

    Scenario("`c` on a human-readable output leaves the JSON output unchanged") {
      Given("an output with `c`")
      val withC = new HumanReadableLines
      And("a JSON output")
      val json = new RecordingJsonWriter

      When("the library consolidates a run of StackSpec into both")
      consolidateWithModuleSelectedInto(withC.withCharacters(withoutColour, Vector(SucceededTests)), json)(_.addRunOf(stackSpecEventLog))

      Then("the JSON output is the one written when it is consolidated alone")
      json.text shouldBe jsonOutputOfRun(stackSpecEventLog).text
    }
  }
}

private object HumanReadableFilteringSpec {

  val stackSpecEventLog: TestRunPart = TestRunPart.Events(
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
}
