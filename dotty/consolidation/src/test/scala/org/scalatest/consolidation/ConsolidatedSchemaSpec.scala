package org.scalatest.consolidation

import org.scalatest.compatible.Assertion
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidatedSchemaSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private def jsonOutputWithModule(moduleNode: String): String =
    s"""{"kind":"root","scalaTestVersion":"${ConsolidatedTestResultState.scalaTestVersion}","buildTool":{"name":"Mill","version":"1.3.1"},"moduleSelectors":[],"failed":false,"startedAt":1000,"endedAt":2000,"duration":1000,"contents":[$moduleNode]}"""

  private def jsonOutputWithModuleContaining(contentNode: String): String =
    jsonOutputWithModule(s"""{"kind":"module","name":"core.test","failed":false,"endedAt":1500,"contents":[$contentNode]}""")

  private def shouldBeInvalid(jsonOutput: String): Assertion = MillPluginDocuments.schemaViolationsOf(jsonOutput) should not be empty

  "JSON output validated against consolidated.schema.json" should {

    for (
      (outcome, detail, fields) <- Vector(
        ("aborted", "no failures and no reason", """"endedAt":1500"""),
        ("aborted", "the reason haltOnFailure", """"reason":"haltOnFailure","endedAt":1500"""),
        ("aborted", "the reason notEnded and an end time", """"reason":"notEnded","endedAt":1500"""),
        ("noTestsMatched", "failures", """"failures":[{"message":"boom"}],"endedAt":1500"""),
        ("noTestsMatched", "a reason", """"reason":"notEnded""""),
        ("notRun", "no reason", """"endedAt":1500"""),
        ("notRun", "the reason notEnded", """"reason":"notEnded""""),
        ("notRun", "failures", """"reason":"haltOnFailure","failures":[{"message":"boom"}],"endedAt":1500"""),
        ("notRun", "no end time", """"reason":"haltOnFailure"""")
      )
    ) {
      s"be invalid if a module has the outcome $outcome with $detail" in {
        shouldBeInvalid(jsonOutputWithModule(s"""{"kind":"module","name":"core.test","failed":${outcome == "aborted"},"outcome":"$outcome",$fields,"contents":[]}"""))
      }
    }

    for (
      (outcome, detail, reason) <- Vector(
        ("aborted", "the reason haltOnFailure", """"reason":"haltOnFailure","""),
        ("notRun", "no reason", ""),
        ("notRun", "the reason notRun", """"reason":"notRun","""),
        ("succeeded", "the reason haltOnFailure", """"reason":"haltOnFailure",""")
      )
    ) {
      s"be invalid if a test has the outcome $outcome with $detail" in {
        val testNode = s"""{"kind":"test","name":"adds","label":"- adds","failed":${outcome == "aborted"},"outcome":"$outcome",$reason"contents":[]}"""
        shouldBeInvalid(jsonOutputWithModuleContaining(s"""{"kind":"run","number":1,"failed":false,"contents":[$testNode]}"""))
      }
    }

    "be invalid if a run has failures but no outcome" in {
      shouldBeInvalid(jsonOutputWithModuleContaining("""{"kind":"run","number":1,"failed":true,"failures":[{"message":"boom"}],"contents":[]}"""))
    }

    "be invalid if a module directly contains a test" in {
      shouldBeInvalid(jsonOutputWithModuleContaining("""{"kind":"test","name":"adds","label":"- adds","failed":false,"outcome":"succeeded","contents":[]}"""))
    }

    for (
      (detail, outcomeAndReason) <- Vector(
        ("no outcome and no reason", ""),
        ("the outcome aborted and the reason haltOnFailure", """"outcome":"aborted","reason":"haltOnFailure","""),
        ("the outcome notRun and the reason notRun", """"outcome":"notRun","reason":"notRun","""),
        ("the outcome notRun and no reason", """"outcome":"notRun","""),
        ("the reason haltOnFailure and no outcome", """"reason":"haltOnFailure",""")
      )
    ) {
      s"be invalid if a module directly contains a suite with $detail" in {
        shouldBeInvalid(
          jsonOutputWithModuleContaining(
            s"""{"kind":"suite","name":"samples.RowSuite","suiteId":"samples.RowSuite","location":{"className":"samples.RowSuite"},"failed":false,$outcomeAndReason"contents":[]}"""
          )
        )
      }
    }

    "be valid if the consolidation ended while a test was running" in {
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
      Vector(written.module, written.runNode, json.node(NodeKind.Test, "adds")).map(_.get("reason")) shouldBe Vector.fill(3)(Some(text("notEnded")))
      MillPluginDocuments.schemaViolationsOf(json.text) shouldBe empty
    }
  }
}
