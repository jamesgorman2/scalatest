package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.Modules

@Modules
final class ModulesScalatestTestCannotRunSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SharedFixtureBuilds with FixtureBuildSteps {

  private val cannotRunModulesHeader: String = "scalatest/test: selected test modules not run:"

  private val modulesWhoseTestsCannotStartHeader: String = "scalatest/test: selected test modules cannot start:"

  private val sharedModulesScalatestTestCannotRun: SharedFixtureBuild =
    sharedFixtureBuildWithAPlainFileAtTheReport(FixtureName.modulesScalatestTestCannotRun, addSharedIndirectTestAndArgsTest)

  private def addShared(build: FixtureBuild): Unit =
    build.appendToBuild("object shared extends SampleModule {\n  def mvnDeps = Seq(mvn\"com.edc::scalatest::3.2.20\")\n}")

  private def addIndirectTest(build: FixtureBuild): Unit =
    addSampleScalaTestModule(build, "indirect", "def moduleDeps = super.moduleDeps ++ Seq(shared)")

  private def addArgsTest(build: FixtureBuild): Unit =
    addSampleScalaTestModule(build, "args", "def mvnDeps = Seq(mvn\"com.edc::scalatest::3.2.20\")", "def testArgsDefault = Seq(\"--not-a-scalatest-argument\")")

  private def addSharedIndirectTestAndArgsTest(build: FixtureBuild): Unit = {
    addShared(build)
    addIndirectTest(build)
    addArgsTest(build)
  }

  private def givenShared(): Unit =
    Given("the build also has the JVM module shared, which is not a test module and whose mvnDeps holds com.edc::scalatest at the release under test")

  private def andIndirectTest(): Unit =
    And("the build also has the JVM test module indirect.test, whose moduleDeps holds shared, whose own mvnDeps holds nothing of this fork, and which holds one test that succeeds")

  private def andArgsTest(): Unit =
    And(
      "the build also has the JVM test module args.test, which tests with com.edc::scalatest at the release under test, holds one test that succeeds, " +
        "and whose testArgsDefault is --not-a-scalatest-argument"
    )

  private def inSharedModulesScalatestTestCannotRun[A](test: FixtureBuild => A): A = {
    givenTheBuild()
    sharedModulesScalatestTestCannotRun.use(test)
  }

  private def givenTheBuild(): Unit = {
    givenABuildThatAddsThePlugin()
    And("the build's JVM test module alpha.test tests with com.edc::scalatest at that release and holds the suite Alpha1, an AnyFunSuite whose test fast succeeds")
    And(
      "the build also has these test modules, each with one test that succeeds: " +
        "munit.test, on the JVM, testing with MUnit; " +
        "utest.test, on the JVM, testing with uTest; " +
        "upstream.test, on the JVM, testing with org.scalatest::scalatest 3.2.20; " +
        "other.test, on the JVM, testing with com.edc::scalatest at a release other than the release under test, which a repository the build uses holds; " +
        "js.test, on Scala.js, testing with com.edc::scalatest at the release under test, in NodeJs; " +
        "native.test, on Native, testing with com.edc::scalatest at the release under test"
    )
    And(
      "the build also has the JVM test module unresolved.test, which tests with com.edc::scalatest at the release under test, holds one test that succeeds, " +
        "and whose mvnDeps also holds com.example::absent:0.0.1, which no repository the build uses holds"
    )
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates a file in <markers>")
    And("<report> is an absolute path at which a file exists")
    And("scalatest/test is invoked as mill -j 2 scalatest/test <selectors> -oH -fJ <report>, each argument reaching mill exactly as written, with no shell expansion")
  }

  private def addSampleScalaTestModule(build: FixtureBuild, module: String, members: String*): Unit =
    build.appendToBuild(moduleWithTestModule(module, "SampleTests, TestModule.ScalaTest", members))

  private def consoleLinesFrom(result: MillCommandResult, header: String): Seq[String] =
    result.consoleLines.dropWhile(line => !line.contains(header))

  private def namesModule(line: String, module: String): Boolean =
    Seq(s"  $module: ", s"  $module must depend on ", s" but $module depends on ").exists(line.contains)

  private def shouldNameModulesScalatestTestCannotRun(result: MillCommandResult, modules: Seq[String]): Unit =
    withClue(result.debugString) {
      result.consoleText should include(cannotRunModulesHeader)
      modules.filterNot(module => result.consoleLines.exists(namesModule(_, module))) shouldBe empty
    }

  private def shouldNameModuleScalatestTestCannotRunWith(result: MillCommandResult, module: String, text: String): Unit =
    withClue(result.debugString) {
      consoleLinesFrom(result, cannotRunModulesHeader).filter(line => namesModule(line, module) && line.contains(text)) should not be empty
    }

  private def shouldNotNameAmongModulesScalatestTestCannotRun(result: MillCommandResult, module: String): Unit =
    withClue(result.debugString) {
      consoleLinesFrom(result, cannotRunModulesHeader).filter(_.contains(module)) shouldBe empty
    }

  private def shouldNameModuleWhoseTestsCannotStartWith(result: MillCommandResult, module: String, failureText: String): Unit =
    withClue(result.debugString) {
      val linesAfterHeader = consoleLinesFrom(result, modulesWhoseTestsCannotStartHeader)
      Seq(s"  $module:", failureText).filterNot(text => linesAfterHeader.exists(_.contains(text))) shouldBe empty
    }

  Feature("Modules scalatest/test cannot run") {

    Scenario("A module selector that resolves to every test module", AreaTag.Arguments) {
      inSharedModulesScalatestTestCannotRun { build =>
        givenShared()
        andIndirectTest()
        andArgsTest()
        whenScalatestTestIsInvokedWith(theModuleSelectors(Seq("__.test")))
        val result = runScalatestTestWithTwoJobs(build)("__.test", "-oH", "-fJ", build.jsonOutputFile.toString)

        Then("Mill reports that scalatest/test failed, with a message naming each of munit.test, utest.test, upstream.test, other.test, js.test and native.test")
        shouldFail(result)
        shouldNameModulesScalatestTestCannotRun(result, Seq("munit.test", "utest.test", "upstream.test", "other.test", "js.test", "native.test"))

        And("that message names args.test with --not-a-scalatest-argument")
        shouldNameModuleScalatestTestCannotRunWith(result, "args.test", "--not-a-scalatest-argument")

        And("that message does not name indirect.test")
        shouldNotNameAmongModulesScalatestTestCannotRun(result, "indirect.test")

        And("that message names unresolved.test as a module whose tests cannot start, with a failure that contains com.example:absent_3:0.0.1")
        shouldNameModuleWhoseTestsCannotStartWith(result, "unresolved.test", "com.example:absent_3:0.0.1")

        shouldStartNoTestAndWriteNoConsolidatedOutput(build, result)
      }
    }
  }
}
