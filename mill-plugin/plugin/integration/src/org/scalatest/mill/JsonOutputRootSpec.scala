package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.CoreTag
import org.scalatest.mill.tags.Json

@Json
final class JsonOutputRootSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with JsonOutputFixture {

  private def onlyContentOf(node: JsonNode): JsonNode = {
    node.contents should have size 1
    node.contents.head
  }

  private def holdsItsTimes(node: JsonNode): Boolean =
    Seq("startedAt", "endedAt", "duration").forall(key => node.field(key).flatMap(_.numOpt).exists(time => time.isWhole && time >= 0))

  Feature("The root, the module and the run in the JSON output") {

    Scenario("One run of one suite is written as the root, module, run, suite and test, each with its times", CoreTag) {
      Given("CalculatorSuite, whose one test, `adds two numbers`, registered at line 5, prints dividing now and succeeds")
      When("the test command is invoked as mill scalatest/test core.test -fJ <report>")
      val json = withJsonOutputFixture("CalculatorSuite")(_.jsonOutputOfTestCommand())

      Then("the JSON output is the root, holding this fork's release, Mill and the module selector, then the module, its run and the run's suite and test, each with its times")
      withClue(s"in ${ujson.write(json.raw, indent = 2)}\n") {
        json("scalaTestVersion") shouldBe ujson.Str(IntegrationEnvironment.pluginVersion)
        json("buildTool") shouldBe ujson.Obj("name" -> "Mill", "version" -> mill.api.BuildInfo.millVersion)
        json("moduleSelectors") shouldBe ujson.Arr(ujson.Obj("selector" -> "core.test", "modules" -> ujson.Arr("core.test")))

        val module = onlyContentOf(json)
        val run = onlyContentOf(module)
        val suite = onlyContentOf(run)
        val test = onlyContentOf(suite)
        val branch = Seq(json, module, run, suite, test)
        branch.map(_.kind) shouldBe Seq(NodeKind.Root, NodeKind.Module, NodeKind.Run, NodeKind.Suite, NodeKind.Test)
        Seq(module, suite, test).map(_.name) shouldBe Seq("core.test", "CalculatorSuite", "adds two numbers")
        branch.filterNot(holdsItsTimes) shouldBe empty
      }
    }
  }
}
