package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.JsonValue
import org.scalatest.events.RunOutcome
import org.scalatest.events.Summary
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FilteringCharactersOnJsonOutputSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with ConsolidatedRuns
    with JsonOutputs {

  import FilteringCharacter.*

  private def jsonOutputWith(filteringCharacters: FilteringCharacter*)(runs: AssembledRun*): JsonOutputRoot = {
    val json = new RecordingJsonWriter(filteringCharacters.toSet)
    // The schema requires a root's times, which the consolidation always gives its root.
    consolidatedRoot(Vector(consolidatedModule(runs)), times = timesBetween(at(0L), at(0L))).writeTo(json)
    JsonOutputRoot(json.schemaValidRoot)
  }

  private def messagesOf(json: JsonOutputRoot, kind: MessageKind, message: String): Vector[JsonValue] =
    (json.root +: json.allNodes)
      .flatMap(_.get("output").fold(Vector.empty[JsonValue])(_.items))
      .filter(item => item("kind") == text(kind.word) && item.get("message").contains(text(message)))

  private def modulesOf(json: JsonOutputRoot, name: ModuleName): Vector[JsonValue] =
    json.allNodes.filter(found => found("kind") == text("module") && found("name") == text(name.value))

  private def runsOf(json: JsonOutputRoot, number: RunNumber, moduleName: ModuleName): Vector[JsonValue] =
    modulesOf(json, moduleName).flatMap(_("contents").items).filter(_("number") == integer(number.value))

  private val shrinksFails: BuiltExecution = endedByFailure("""TestFailed(message: "too small")""")

  private val hasSize0Succeeds: BuiltNode.Test = testNode("has size 0", BuiltExecution.succeeded)

  private final case class NamedNode(character: FilteringCharacter, kind: NodeKind, name: String, outcome: String, node: BuiltNode)

  private val nodesEachCharacterNames = Vector(
    NamedNode(SucceededTests, NodeKind.Test, "pushes", "succeeded", testNode("pushes", BuiltExecution.succeeded)),
    NamedNode(IgnoredTests, NodeKind.Test, "peeks", "ignored", testNode("peeks", BuiltExecution.ignored).copy(ignored = true)),
    NamedNode(PendingTests, NodeKind.Test, "clears", "pending", testNode("clears", BuiltExecution.pending)),
    NamedNode(PendingScopes, NodeKind.Scope, "A queue", "pending", scopeNode("A queue", BuiltExecution.pending)())
  )

  private final case class NamedMessage(character: FilteringCharacter, kind: MessageKind, message: String, place: String, run: AssembledRun)

  private val messagesEachCharacterNames = Vector(
    NamedMessage(
      InfoMessages,
      MessageKind.Info,
      "checked",
      "in the failed test `pops` of suite `StackSpec`",
      runHolding(suiteNode("StackSpec")(testNode("pops", endedByFailure("""TestFailed(message: "the stack is empty")""").withMessages(providedInfo("checked")))))
    ),
    NamedMessage(
      MarkupMessages,
      MessageKind.Markup,
      "*all added*",
      "in run 1 of `core.test`, outside any suite",
      assembledRun(output = Vector(runMessage("""MarkupProvided(text: "*all added*")""")))
    )
  )

  private final case class HeaderNode(character: FilteringCharacter, kind: NodeKind, name: String, outcome: String, childDescription: String, node: BuiltNode)

  private val nodesKeptAsHeaders = Vector(
    HeaderNode(PendingScopes, NodeKind.Scope, "A heap", "pending", "the failed test `shrinks`", scopeNode("A heap", BuiltExecution.pending)(testNode("shrinks", shrinksFails))),
    HeaderNode(
      SucceededTests,
      NodeKind.Test,
      "runs inner",
      "succeeded",
      "suite `InnerSpec`",
      testNodeRunning("runs inner", BuiltExecution.succeeded)(suiteNode("InnerSpec")())
    )
  )

  private final case class NodeNeverOmitted(nodeKind: String, description: String, shown: JsonOutputRoot => Vector[JsonValue])

  private val nodesNeverOmitted = Vector(
    NodeNeverOmitted("module", "module `core.test`", modulesOf(_, ModuleName("core.test"))),
    NodeNeverOmitted("run", "run 1 of `core.test`", runsOf(_, RunNumber(1), ModuleName("core.test"))),
    NodeNeverOmitted("suite", "suite `CalculatorSuite`", _.nodes(NodeKind.Suite, "CalculatorSuite"))
  )

  Feature("Filtering characters on JSON output") {

    Rule("Each filtering character omits the nodes and messages it names") {

      for (example <- nodesEachCharacterNames) {
        Scenario(s"A filtering character omits each node it names: `${example.character.character}`, ${example.kind.word} `${example.name}`") {
          Given(s"${example.kind.word} `${example.name}` of suite `StackSpec` has the outcome ${example.outcome}")
          And(s"${example.kind.word} `${example.name}` holds no suite, scope or test")
          val run = runHolding(suiteNode("StackSpec")(example.node))

          When(s"the consolidation writes the JSON output with the filtering character `${example.character.character}`")
          val json = jsonOutputWith(example.character)(run)

          Then(s"the JSON output should not show ${example.kind.word} `${example.name}`")
          json.nodes(example.kind, example.name) shouldBe empty
        }
      }

      for (example <- messagesEachCharacterNames) {
        Scenario(s"A filtering character omits each message it names: `${example.character.character}`, ${example.kind.word} `${example.message}`") {
          Given(s"the ${example.kind.word} `${example.message}` was sent ${example.place}")

          When(s"the consolidation writes the JSON output with the filtering character `${example.character.character}`")
          val json = jsonOutputWith(example.character)(example.run)

          Then(s"the JSON output should not show the ${example.kind.word} `${example.message}`")
          messagesOf(json, example.kind, example.message) shouldBe empty
        }
      }
    }

    Rule("A node that a filtering character names is kept as a header where a node beneath it is kept") {

      for (example <- nodesKeptAsHeaders) {
        Scenario(s"A ${example.kind.word} named by a filtering character keeps its outcome where a node beneath it is kept") {
          Given(s"${example.kind.word} `${example.name}` of suite `HeapSpec` has the outcome ${example.outcome}")
          And(s"${example.kind.word} `${example.name}` holds only ${example.childDescription}")
          val run = runHolding(suiteNode("HeapSpec")(example.node))

          When(s"the consolidation writes the JSON output with the filtering character `${example.character.character}`")
          val json = jsonOutputWith(example.character)(run)

          Then(s"the JSON output should show ${example.kind.word} `${example.name}` as ${example.outcome}")
          json.node(example.kind, example.name)("outcome") shouldBe text(example.outcome)
        }
      }

      Scenario("A pending scope kept as a header is shown without its alert under `r`") {
        Given("scope `A heap` of suite `HeapSpec` is pending")
        And("test `shrinks` in scope `A heap` failed")
        And("scope `A heap` sent the alert `heap resized`")
        val run = runHolding(suiteNode("HeapSpec")(scopeNode("A heap", BuiltExecution.pending.withMessages(providedAlert("heap resized")))(testNode("shrinks", shrinksFails))))

        When("the consolidation writes the JSON output with the filtering character `r`")
        val json = jsonOutputWith(PendingScopes)(run)

        Then("the JSON output should not show the alert `heap resized`")
        messagesOf(json, MessageKind.Alert, "heap resized") shouldBe empty
      }
    }

    Rule("A scope that has not failed is omitted where it holds child scopes or tests and filtering characters omit them all") {

      Scenario("A scope whose only child scope is omitted is itself omitted under `c`") {
        Given("scope `A set` of suite `StackSpec` holds only scope `when empty`")
        And("scope `when empty` holds only test `has size 0`")
        And("test `has size 0` succeeded")
        val run = runHolding(suiteNode("StackSpec")(scopeNode("A set")(scopeNode("when empty")(hasSize0Succeeds))))

        When("the consolidation writes the JSON output with the filtering character `c`")
        val json = jsonOutputWith(SucceededTests)(run)

        Then("the JSON output should not show scope `A set`")
        json.nodes(NodeKind.Scope, "A set") shouldBe empty
      }

      Scenario("A scope that sent an info is omitted where its only test is omitted under `c`") {
        Given("scope `A set` of suite `StackSpec` holds only test `has size 0`")
        And("test `has size 0` succeeded")
        And("scope `A set` sent the info `built`")
        val run = runHolding(suiteNode("StackSpec")(scopeNode("A set", BuiltExecution().withMessages(providedInfo("built")))(hasSize0Succeeds)))

        When("the consolidation writes the JSON output with the filtering character `c`")
        val json = jsonOutputWith(SucceededTests)(run)

        Then("the JSON output should not show scope `A set`")
        json.nodes(NodeKind.Scope, "A set") shouldBe empty
      }

      Scenario("A failed scope is kept where its tests are all omitted under `c`") {
        Given("scope `A repo` of suite `RepoSpec` has failed")
        And("scope `A repo` holds only test `saves`")
        And("test `saves` succeeded")
        val run = runEndedAs(RunOutcome.Aborted)(
          suiteNode("RepoSpec", BuiltExecution.aborted)(scopeNode("A repo", BuiltExecution.aborted)(testNode("saves", BuiltExecution.succeeded)))
        )

        When("the consolidation writes the JSON output with the filtering character `c`")
        val json = jsonOutputWith(SucceededTests)(run)

        Then("the JSON output should show scope `A repo`")
        json.nodes(NodeKind.Scope, "A repo") should have size 1
      }

      Scenario("A scope with no child scope or test is kept under `c`") {
        Given("scope `A queue` of suite `StackSpec` holds no scope or test")
        And("scope `A queue` has no outcome")
        val run = runHolding(suiteNode("StackSpec")(scopeNode("A queue")()))

        When("the consolidation writes the JSON output with the filtering character `c`")
        val json = jsonOutputWith(SucceededTests)(run)

        Then("the JSON output should show scope `A queue`")
        json.nodes(NodeKind.Scope, "A queue") should have size 1
      }
    }

    Rule("Modules, runs and suites are kept whatever filtering characters omit beneath them") {

      for (example <- nodesNeverOmitted) {
        Scenario(s"A ${example.nodeKind} holding only omitted tests is kept under `c`") {
          Given("run 1 of `core.test` ran only suite `CalculatorSuite`")
          And("suite `CalculatorSuite` holds only test `adds`")
          And("test `adds` succeeded")
          val run = runHolding(suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.succeeded)))

          When("the consolidation writes the JSON output with the filtering character `c`")
          val json = jsonOutputWith(SucceededTests)(run)

          Then(s"the JSON output should show ${example.description}")
          example.shown(json) should have size 1
        }
      }
    }

    Rule("A run's summary counts every test whatever filtering characters omit") {

      Scenario("A run's summary counts the succeeded test omitted under `c`") {
        Given("run 1 of `core.test` ran only test `adds`")
        And("test `adds` succeeded")
        And("run 1 reported a summary counting 1 succeeded test")
        val summary = Summary(1, 0, 0, 0, 0, 1, 0, 0)
        val run = assembledRun(
          assembledEventStream(
            Vector(suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.succeeded))),
            closing = Some(RunClosing(at(0L), None, Some(summary)))
          )
        )

        When("the consolidation writes the JSON output with the filtering character `c`")
        val json = jsonOutputWith(SucceededTests)(run)

        Then("the JSON output should show run 1's summary counting 1 succeeded test")
        runsOf(json, RunNumber(1), ModuleName("core.test")).map(_("summary")("testsSucceededCount")) shouldBe Vector(integer(1L))
      }
    }

    Rule("The JSON output records the filtering characters it was written with") {

      Scenario("The JSON output records the filtering characters it was written with in their fixed order") {
        When("the consolidation writes the JSON output with the filtering characters `o` and `c`")
        val json = jsonOutputWith(InfoMessages, SucceededTests)()

        Then("the JSON output should record the filtering characters `c` then `o` as applied")
        json.root("filteringCharacters") shouldBe arrayOf(text("c"), text("o"))
      }

      Scenario("The JSON output written without filtering characters records none") {
        When("the consolidation writes the JSON output with no filtering character")
        val json = jsonOutputWith()()

        Then("the JSON output should record no filtering character as applied")
        json.root.get("filteringCharacters") shouldBe None
      }
    }
  }
}
