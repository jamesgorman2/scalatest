package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModuleDirectoryContentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ScalatestCommandInvocationSteps {

  private val coreTest: String = "core.test"

  private val leftover: String = "leftover.txt"

  private val report: String = "report.json"

  private def fileNamesInTheModuleDirectory(world: ScalatestCommandWorld): Set[String] = world.filesInTheModuleDirectory(coreTest).keySet.map(_.last)

  private def givenAnEarlierEvaluationOfScalatestTestLeftTheLeftoverInTheModuleDirectory(world: ScalatestCommandWorld): Unit = {
    Given(s"Alpha1's test fast creates the file $leftover in its working directory when it runs")
    val fastCreatingTheLeftover = SampleTest("fast", writesFile = Some(leftover))
    world.build.addTestModule(coreTest, ScenarioTestModule(suites = Seq(SampleSuite("Alpha1", Seq(fastCreatingTheLeftover)))))

    And(s"scalatest/test has run core.test with no arguments, and $leftover exists in a folder inside the module directory")
    world.scalatestTestWritingJsonOutput(report, Seq(coreTest))
    fileNamesInTheModuleDirectory(world) should contain(leftover)

    And("the JSON output file has since been deleted")
    world.files.delete(report)
  }

  private def noLeftoverExistsInTheModuleDirectory(keyword: String => Unit, world: ScalatestCommandWorld): Unit = {
    keyword(s"no file $leftover exists in the module directory or in any folder inside it")
    fileNamesInTheModuleDirectory(world) should not contain leftover
  }

  Feature("The module directory") {

    Scenario("An evaluation of scalatest/test whose suite matchers match no test class deletes the file an earlier evaluation of scalatest/test left in the module directory") {
      ScalatestCommandWorld.within { world =>
        givenAnEarlierEvaluationOfScalatestTestLeftTheLeftoverInTheModuleDirectory(world)
        whenInvokedWithTheArguments(world, report, Seq(coreTest))("--", "-w", "samples.Gamma")

        noLeftoverExistsInTheModuleDirectory(Then, world)
      }
    }

    Scenario("An evaluation of scalatest/test that fails on a ScalaTest argument deletes the file an earlier evaluation of scalatest/test left in the module directory") {
      ScalatestCommandWorld.within { world =>
        givenAnEarlierEvaluationOfScalatestTestLeftTheLeftoverInTheModuleDirectory(world)
        val run = whenInvokedWithTheArguments(world, report, Seq(coreTest))("--", "foo")

        Then("scalatest/test fails with a message naming foo")
        failureMessageOf(run) should include("invalid ScalaTest argument foo")

        noLeftoverExistsInTheModuleDirectory(And, world)
      }
    }
  }
}
