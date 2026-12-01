package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.StubTestCommandBuild.jvmModule

final class ModuleFolderContentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val coreTest: ModuleName = ModuleName("core.test")

  private val leftover: String = "leftover.txt"

  private def givenAnEarlierTestCommandLeftTheLeftoverInTheModuleFolder(moduleFolders: InMemoryModuleFolders): Unit = {
    Given(s"Alpha1's test fast creates the file $leftover in its working directory when it runs")
    And(s"the test command has run core.test with no arguments, and $leftover exists in a folder inside the module folder")
    moduleFolders.write(coreTest, s"sandbox/$leftover", "left over")
    And("the JSON output file has since been deleted")
  }

  private def whenTheTestCommandRunsCoreTestWritingJsonOutput(moduleFolders: InMemoryModuleFolders, arguments: String*): Either[TestCommandFailure, Unit] = {
    When(s"the test command runs core.test, writing JSON output, with ${arguments.mkString(" ")}")
    val build = new StubTestCommandBuild(Seq(jvmModule(coreTest.value)), selection = StubTestCommandBuild.modulesTheSelectorsName)
    new TestCommandUnderTest(build, clearedModuleFolder = moduleFolders.cleared).execute(Seq(coreTest.value, "-fJ", "report.json") ++ arguments*)
  }

  Feature("The module folder") {

    Scenario("A test command whose class globs match no test class deletes the file an earlier test command left in the module folder") {
      val moduleFolders = new InMemoryModuleFolders
      givenAnEarlierTestCommandLeftTheLeftoverInTheModuleFolder(moduleFolders)
      whenTheTestCommandRunsCoreTestWritingJsonOutput(moduleFolders, "--", "samples.Gamma*")

      Then(s"no file $leftover exists in the module folder or in any folder inside it")
      moduleFolders.files(coreTest).keys.map(file => Path.of(file).getFileName.toString) should not contain leftover
    }

    Scenario("A test command that fails on a framework argument leaves the file an earlier test command left in the module folder") {
      val moduleFolders = new InMemoryModuleFolders
      givenAnEarlierTestCommandLeftTheLeftoverInTheModuleFolder(moduleFolders)
      val earlierFiles = moduleFolders.files(coreTest)
      val result = whenTheTestCommandRunsCoreTestWritingJsonOutput(moduleFolders, "--", "--", "foo")

      Then("the test command fails with a message naming foo")
      result.swap.getOrElse(fail("the test command succeeded")).message should include("foo")

      And(s"the module folder and every folder inside it hold the files they held before the test command ran, $leftover among them, each with the content it had")
      moduleFolders.files(coreTest) shouldBe earlierFiles
    }
  }
}
