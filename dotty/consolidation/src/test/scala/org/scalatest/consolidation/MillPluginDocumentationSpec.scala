package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.ConsolidationState
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.events.TestEvent
import org.scalatest.events.DecodedStackFrame
import org.scalatest.events.DecodedThrowable
import org.scalatest.events.JsonValue
import org.scalatest.events.Summary
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class MillPluginDocumentationSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private def keysDefinedIn(document: String): Set[String] = {
    val bulletLeads = """(?m)^\s*- ((?:`\w+`(?:, | or | and )?)+)(?: — |\.$)""".r
    val objectShapes = """\{[^{}]*\}""".r
    val listsAfterColon = """: ((?:`\w+`, )+`\w+`)\.""".r
    val backticked = """`(\w+)`""".r
    val quoted = """"(\w+)"""".r
    val fromBullets = bulletLeads.findAllMatchIn(document).flatMap(lead => backticked.findAllMatchIn(lead.group(1)))
    val fromLists = listsAfterColon.findAllMatchIn(document).flatMap(list => backticked.findAllMatchIn(list.group(1)))
    val fromShapes = objectShapes.findAllMatchIn(document).flatMap(shape => quoted.findAllMatchIn(shape.matched))
    (fromBullets ++ fromLists ++ fromShapes).map(_.group(1)).toSet
  }

  private def jsonOutputHolding(moduleNode: String): String =
    s"""{"kind":"root","scalaTestVersion":"${ConsolidationState.scalaTestVersion}","buildTool":{"name":"Mill","version":"1.3.1"},"moduleSelectors":[],"failed":false,"startedAt":1000,"endedAt":2000,"duration":1000,"contents":[$moduleNode]}"""

  private def jsonOutputWhoseModuleContains(contentNode: String): String =
    jsonOutputHolding(s"""{"kind":"module","name":"core.test","failed":false,"endedAt":1500,"contents":[$contentNode]}""")

  private def whenAToolValidatesAgainstTheSchema(jsonOutput: String): Vector[String] = {
    When("a tool validates the JSON output against consolidated.schema.json")
    MillPluginDocuments.schemaViolationsOf(jsonOutput)
  }

  private def thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations: Vector[String]): Unit = {
    Then("consolidated.schema.json should refuse the JSON output")
    violations should not be empty
  }

  private def keysOf(value: JsonValue): Set[String] =
    value match {
      // A config map's keys are the run's own, not the format's.
      case JsonValue.Object(fields) => fields.flatMap((key, field) => if (key == "configMap") Set(key) else keysOf(field) + key).toSet
      case JsonValue.Array(items) => items.flatMap(keysOf).toSet
      case _ => Set.empty
    }

  private def jsonOutputWithEveryKey: JsonValue = {
    // The fixture holds no succeeded test, so `c` adds `filteringCharacters` without omitting a node.
    val json = new RecordingJsonWriter(Set(OutputFilter.SucceededTests))
    val clock = clockAt(1000L)
    val consolidation = startedWithModuleSelected(clock)
    consolidation.add(CapturedIO.Stderr("discovering\n"))
    consolidation.addFailure("discovery failed")
    clock.setTo(1100L)
    consolidation.module(module).start()
    consolidation.addRun(module) { feed =>
      runEventsWithEveryKey.foreach(event => feed.add(event))
      feed.add(CapturedIO.Stdout("dividing\n"))
      feed.addFailure("the event log ended early")
    }
    clock.setTo(1900L)
    consolidation.module(module).end()
    clock.setTo(2000L)
    consolidation.endInto(json)
    json.root
  }

  private def runEventsWithEveryKey: Vector[RunEvent] = {
    val notated = runEventsFrom(TestRunPart.Events(
      """
      run started
      structure
        suite "RowSuite", class "samples.RowSuite"
          scope "A row", label "A row"
            test "adds", label "- adds"
      structure
        suite "SkippedSuite", class "samples.SkippedSuite"
      suite "RowSuite": SuiteStarting(threadName: "pool-1")
      scope "A row": ScopeOpened(location: TopOfMethod("samples.RowSuite", "def row(): Unit"))
      scope "A row": InfoProvided(message: "in a scope", throwable: java.lang.IllegalStateException "checked")
      test "adds": TestStarting(location: LineInFile(7, "RowSuite.scala", Some("/build/RowSuite.scala")), threadName: "pool-1")
      test "adds": MarkupProvided(text: "*markup*")
      test "adds": TestFailed(message: "1 did not equal 2", throwable: org.scalatest.exceptions.TestFailedException "1 did not equal 2" at /build/RowSuite.scala:8, duration: 5)
      scope "A row": ScopeClosed
      suite "RowSuite": SuiteCompleted(duration: 9)
      run: InfoProvided(message: "outside any suite", location: LineInFile(3, "RowSuite.scala", None))
      run ended aborted
      """
    ))
    val shared = new DecodedThrowable("java.io.IOException", None, None, false, Vector.empty)
    val thrown = new DecodedThrowable(
      "java.lang.IllegalStateException",
      Some("boom"),
      None,
      false,
      Vector(
        DecodedStackFrame("samples.Row", "add", Some("Row.scala"), Some(3), false, "samples.Row.add(Row.scala:3)"),
        DecodedStackFrame("java.lang.Thread", "sleep", None, Some(-2), true, "java.lang.Thread.sleep(Native Method)")
      ),
      Some(shared),
      Vector(shared)
    )
    val runLevelEvents = Vector(
      TestEvent.RunStarting(3, Map("zone" -> "UTC"), None, "main", 100L),
      TestEvent.DiscoveryStarting("main", 110L),
      TestEvent.DiscoveryCompleted(Some(15L), "main", 125L)
    ).map(runEvent)
    val runAborted = runEvent(TestEvent.RunAborted("boom", Some(thrown), Some(400L), Some(Summary(1, 2, 3, 4, 5, 6, 7, 8)), None, "main", 500L))
    (notated.head +: runLevelEvents) ++ notated.tail.init ++ Vector(runAborted, notated.last)
  }

  Feature("The Mill plugin's documents describe the JSON output") {

    Scenario("The JSON schema refuses a module's outcome aborted without its failures or a reason") {
      Given("a JSON output whose ended module has the outcome aborted but no failures and no reason")
      val jsonOutput = jsonOutputHolding("""{"kind":"module","name":"core.test","failed":true,"outcome":"aborted","endedAt":1500,"contents":[]}""")

      val violations = whenAToolValidatesAgainstTheSchema(jsonOutput)

      thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations)
    }

    for (
      (present, fields) <- Vector(
        ("failures", """"failures":[{"message":"boom"}],"endedAt":1500"""),
        ("a reason", """"reason":"notEnded"""")
      )
    ) {
      Scenario(s"The JSON schema refuses a module's outcome noTestsMatched with $present") {
        Given(s"a JSON output whose module has the outcome noTestsMatched and $present")
        val jsonOutput = jsonOutputHolding(s"""{"kind":"module","name":"core.test","failed":false,"outcome":"noTestsMatched",$fields,"contents":[]}""")

        val violations = whenAToolValidatesAgainstTheSchema(jsonOutput)

        thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations)
      }
    }

    for (
      (outcome, detail, fields) <- Vector(
        ("notRun", "no reason", ""),
        ("notRun", "failures", """"reason":"haltOnFailure","failures":[{"message":"boom"}],"""),
        ("aborted", "the reason haltOnFailure", """"reason":"haltOnFailure",""")
      )
    ) {
      Scenario(s"The JSON schema refuses a module's outcome $outcome with $detail") {
        Given(s"a JSON output whose ended module has the outcome $outcome and $detail")
        val jsonOutput = jsonOutputHolding(s"""{"kind":"module","name":"core.test","failed":false,"outcome":"$outcome",$fields"endedAt":1500,"contents":[]}""")

        val violations = whenAToolValidatesAgainstTheSchema(jsonOutput)

        thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations)
      }
    }

    for (
      (outcome, detail, reason) <- Vector(
        ("notRun", "no reason", ""),
        ("aborted", "the reason haltOnFailure", """"reason":"haltOnFailure",""")
      )
    ) {
      Scenario(s"The JSON schema refuses a test node's outcome $outcome with $detail") {
        Given(s"a JSON output whose run holds a test node with the outcome $outcome and $detail")
        val testNode = s"""{"kind":"test","name":"adds","label":"- adds","failed":false,"outcome":"$outcome",$reason"contents":[]}"""
        val jsonOutput = jsonOutputWhoseModuleContains(s"""{"kind":"run","number":1,"failed":false,"contents":[$testNode]}""")

        val violations = whenAToolValidatesAgainstTheSchema(jsonOutput)

        thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations)
      }
    }

    Scenario("The JSON schema refuses a run's failures without its outcome") {
      Given("a JSON output whose run holds a failure but no outcome")
      val jsonOutput = jsonOutputHolding(
        """{"kind":"module","name":"core.test","failed":true,"endedAt":1500,"contents":[{"kind":"run","number":1,"failed":true,"failures":[{"message":"boom"}],"contents":[]}]}"""
      )

      val violations = whenAToolValidatesAgainstTheSchema(jsonOutput)

      thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations)
    }

    Scenario("The JSON schema accepts the JSON output of a run the consolidation ended before") {
      Given("a consolidation that ends while a module's run is running a test, with no failure attached")
      val json = new RecordingJsonWriter
      val consolidation = startedWithModuleSelected()
      consolidation.module(module).start()
      val run = consolidation.module(module).addRun(None)
      runEventsFrom(TestRunPart.Events(
        """
        run started
        structure
          suite "RowSuite", class "samples.RowSuite"
            test "adds", label "- adds"
        suite "RowSuite": SuiteStarting
        test "adds": TestStarting
        """
      )).foreach(run.add)
      consolidation.endInto(json)
      val written = JsonOutputRoot(json.root)

      And("its JSON output gives the module, the run and the test the reason notEnded")
      Vector(written.module, written.runNode, json.node(NodeKind.Test, "adds")).map(_.get("reason")) shouldBe Vector.fill(3)(Some(text("notEnded")))

      val violations = whenAToolValidatesAgainstTheSchema(json.text)

      Then("consolidated.schema.json should accept the JSON output")
      violations shouldBe empty
    }

    Scenario("The JSON schema refuses a test node in a module's contents") {
      Given("a JSON output whose module holds a test node in its contents")
      val jsonOutput = jsonOutputWhoseModuleContains("""{"kind":"test","name":"adds","label":"- adds","failed":false,"outcome":"succeeded","contents":[]}""")

      val violations = whenAToolValidatesAgainstTheSchema(jsonOutput)

      thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations)
    }

    for (
      (suite, outcome) <- Vector(
        ("completed", ""),
        ("is aborted with the reason notRun", """"outcome":"aborted","reason":"notRun",""")
      )
    ) {
      Scenario(s"The JSON schema refuses a suite node in a module's contents that $suite") {
        Given(s"a JSON output whose module holds in its contents a suite node that $suite")
        val jsonOutput = jsonOutputWhoseModuleContains(
          s"""{"kind":"suite","name":"samples.RowSuite","suiteId":"samples.RowSuite","location":{"className":"samples.RowSuite"},"failed":false,$outcome"contents":[]}"""
        )

        val violations = whenAToolValidatesAgainstTheSchema(jsonOutput)

        thenConsolidatedSchemaShouldRefuseTheJsonOutput(violations)
      }
    }

    Scenario("The README links JSON.md") {
      Given("the Mill plugin's README")
      val readme = MillPluginDocuments.read("README.md")

      Then("it links JSON.md")
      readme should include("](JSON.md)")
    }

    Scenario("JSON.md defines every key the JSON output holds") {
      Given("JSON output holding every kind of node and record, each with every key the JSON output can give it")
      val keys = keysOf(jsonOutputWithEveryKey)

      When("the keys JSON.md defines are read")
      val defined = keysDefinedIn(MillPluginDocuments.read("JSON.md"))

      Then("JSON.md defines each of them")
      keys.diff(defined) shouldBe empty
    }
  }
}
