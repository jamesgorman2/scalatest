package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailedNodesInTheJsonOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  Feature("Failed nodes in the JSON output") {
    info("The JSON output shows whether each node failed: the root, each module, each run, and each suite, scope and test.")

    Scenario("The JSON output shows a failed suite as failed where its test has not failed") {
      Given("suite `StackSpec` has failed")
      And("test `pushes` of suite `StackSpec` has not failed")
      val root = rootOfRunHolding(suiteNode("StackSpec", abortedByRuntimeException("database unreachable"))(testNode("pushes", BuiltExecution.succeeded)))

      When("the consolidation writes the JSON output")
      val json = jsonOutputOf(root)

      Then("the JSON output should show suite `StackSpec` as failed")
      json.node(NodeKind.Suite, "StackSpec")("failed") shouldBe bool(true)
      And("the JSON output should show test `pushes` as not failed")
      json.node(NodeKind.Test, "pushes")("failed") shouldBe bool(false)
    }
  }
}
