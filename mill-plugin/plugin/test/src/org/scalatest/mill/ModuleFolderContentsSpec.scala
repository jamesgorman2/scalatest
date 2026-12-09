package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModuleFolderContentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with TestCommandInvocationSteps {

  private val coreTest: ModuleName = ModuleName("core.test")

  private val leftover: Path = Path.of("leftover.txt")

  private val report: String = "report.json"

  private val workingDirectory: Path = Path.of("sandbox")

  private def runningCoreTestWritingJsonOutput(world: TestCommandWorld, arguments: String*): Either[TestCommandFailure, Unit] =
    world.testCommand.execute(Seq(coreTest.value, "-fJ", world.outputFiles.pathOf(report).toString) ++ arguments*)

  private def givenAnEarlierEvaluationOfScalatestTestLeftTheLeftoverInTheModuleFolder(): TestCommandWorld = {
    val world = TestCommandWorld.withSuites()
    Given(s"Alpha1's test fast creates the file $leftover in its working directory when it runs")
    val fastCreatingTheLeftover = SampleTest.running("fast")(world.moduleFolders.write(coreTest, workingDirectory.resolve(leftover), ""))
    world.add(Nil, coreTest.value -> Seq(SampleSuite("Alpha1", Seq(fastCreatingTheLeftover))))

    And(s"scalatest/test has run core.test with no arguments, and $leftover exists in a folder inside the module folder")
    runningCoreTestWritingJsonOutput(world)

    And("the JSON output file has since been deleted")
    world.outputFiles.delete(report)
    world
  }

  private def whenScalatestTestRunsCoreTestWritingJsonOutput(world: TestCommandWorld, arguments: String*): Either[TestCommandFailure, Unit] = {
    When(s"scalatest/test runs core.test, writing JSON output, with ${arguments.mkString(" ")}")
    runningCoreTestWritingJsonOutput(world, arguments*)
  }

  Feature("The module folder") {

    Scenario("An evaluation of scalatest/test whose class globs match no test class deletes the file an earlier evaluation of scalatest/test left in the module folder") {
      val world = givenAnEarlierEvaluationOfScalatestTestLeftTheLeftoverInTheModuleFolder()
      whenScalatestTestRunsCoreTestWritingJsonOutput(world, "--", "samples.Gamma*")

      Then(s"no file $leftover exists in the module folder or in any folder inside it")
      world.moduleFolders.fileNames(coreTest) should not contain leftover
    }

    Scenario("An evaluation of scalatest/test that fails on a framework argument leaves the file an earlier evaluation of scalatest/test left in the module folder") {
      val world = givenAnEarlierEvaluationOfScalatestTestLeftTheLeftoverInTheModuleFolder()
      val earlierFiles = world.moduleFolders.files(coreTest)
      val result = whenScalatestTestRunsCoreTestWritingJsonOutput(world, "--", "--", "foo")

      Then("scalatest/test fails with a message naming foo")
      failureMessageOf(result) should include("foo")

      And(s"the module folder and every folder inside it hold the files they held before scalatest/test ran, $leftover among them, each with the content it had")
      world.moduleFolders.files(coreTest) shouldBe earlierFiles
      world.moduleFolders.fileNames(coreTest) should contain(leftover)
    }
  }
}
