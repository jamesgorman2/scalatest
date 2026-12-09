package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import scala.compiletime.testing.Error
import scala.compiletime.testing.typeCheckErrors

final class TestCommandArgumentsSetByAModuleSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  private val integrationTests: ArgumentValueName = ArgumentValueName("integrationTests")

  private val shared: ArgumentValueName = ArgumentValueName("shared")

  private val coreIt: String = "core.it"

  private val slow: TagName = TagName("samples.Slow")

  private val jsonReport: String = "reports/integration.json"

  private final case class RefusedConsolidatedTest(description: String, compile: () => List[Error])

  private val refusedConsolidatedTests: Seq[RefusedConsolidatedTest] = Seq(
    RefusedConsolidatedTest(
      "a `ConsolidatedTest` module with an output argument that shows JSON output",
      () => typeCheckErrors("""Scalatest.Consolidation.select("core.it").o(Scalatest.Consolidation.J)""")
    ),
    RefusedConsolidatedTest(
      s"a `ConsolidatedTest` module with an output argument that writes JSON output without colour to `$jsonReport`",
      () => typeCheckErrors("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.J.w, "reports/integration.json")""")
    ),
    RefusedConsolidatedTest(
      "a `ConsolidatedTest` module that selects the module `core`, which is not a test module, by its reference in the build",
      () => {
        // The same call compiles when given a test module, so the build is refused because `core` is not a test module.
        assertCompiles("""{
          val core: mill.javalib.TestModule = ???
          Scalatest.Consolidation.select(core)
        }""")
        typeCheckErrors("""{
          val core: mill.javalib.JavaModule = ???
          Scalatest.Consolidation.select(core)
        }""")
      }
    )
  )

  Feature("Arguments of `scalatest/test` set by a module") {

    Rule("A `ConsolidatedTest` module's class globs and framework arguments select the tests that run") {

      def givenTheBackground(): (SampleJvmModules, NamedArgumentValue) = {
        val modules = theTestModuleHoldsTheLedgerTests(Given)
        (modules, theConsolidatedTestModuleSetsTheModuleSelector(And))
      }

      Scenario("A framework argument set by a `ConsolidatedTest` module selects the tagged tests") {
        val (modules, selectingCoreIt) = givenTheBackground()
        val consolidatedTest = sets(And, selectingCoreIt, s"a framework argument that selects the tests tagged `${slow.value}`")(_.n(slow.value))

        whenPriyaRunsTheConsolidatedTestModuleSuccessfully(modules, consolidatedTest)

        theConsolidatedOutputShouldShow(Then, modules, "the test `writes the ledger`", "- writes the ledger")
        theConsolidatedOutputShouldNotShow(But, modules, "the test `reads the ledger`", "- reads the ledger")
      }

      Scenario("Class globs set by a `ConsolidatedTest` module select the test classes that run") {
        val (modules, selectingCoreIt) = givenTheBackground()
        val consolidatedTest = sets(And, selectingCoreIt, "the class glob `samples.LedgerWrite*`")(_.classes("samples.LedgerWrite*"))

        whenPriyaRunsTheConsolidatedTestModuleSuccessfully(modules, consolidatedTest)

        theConsolidatedOutputShouldShow(Then, modules, "the suite `samples.LedgerWriteIt`", "LedgerWriteIt:")
        theConsolidatedOutputShouldNotShow(But, modules, "the suite `samples.LedgerReadIt`", "LedgerReadIt:")
      }
    }

    Rule("A `ConsolidatedTest` module's output arguments choose the outputs of `scalatest/test`") {

      Scenario("An output argument set by a `ConsolidatedTest` module writes the output it names") {
        val modules = theBuildHasTheTestModuleCoreIt(Given)
        val selectingCoreIt = theConsolidatedTestModuleSetsTheModuleSelector(And)
        val consolidatedTest = sets(And, selectingCoreIt, s"an output argument that writes JSON output to `$jsonReport`")(_.f(Consolidation.J, jsonReport))

        whenPriyaRunsTheConsolidatedTestModuleSuccessfully(modules, consolidatedTest)

        Then(s"`$jsonReport` should hold the JSON output of the tests of `$coreIt`")
        modules.outputFiles.jsonRoot(jsonReport).moduleNodeNames shouldBe Seq(coreIt)
      }
    }

    Rule("A `ConsolidatedTest` module can override an argument of the argument value it starts from") {

      def givenTheBackground(): (SampleJvmModules, NamedArgumentValue) = {
        val modules = theBuildHasTheTestModuleCoreIt(Given)
        And(s"the argument value `${shared.value}` sets the module selector `$coreIt`")
        val sharedValue = NamedArgumentValue(shared, Consolidation.select(coreIt))
        (modules, sets(And, sharedValue, "an output argument that shows human-readable output")(_.o(Consolidation.H)))
      }

      Scenario("A later `-o` output argument replaces the one the `ConsolidatedTest` module starts from") {
        val (modules, sharedValue) = givenTheBackground()
        val consolidatedTest = setsAnOutputArgumentThatShowsNoConsolidatedOutput(And, startsFromShared(And, integrationTests, sharedValue))

        whenPriyaRunsTheConsolidatedTestModuleSuccessfully(modules, consolidatedTest)

        Then("the consolidated output should not be shown")
        modules.testCommand.stdout shouldBe empty
      }

      Scenario("A `ConsolidatedTest` module leaves the argument value it starts from unchanged") {
        val (modules, sharedValue) = givenTheBackground()
        setsAnOutputArgumentThatShowsNoConsolidatedOutput(And, startsFromShared(And, integrationTests, sharedValue))
        val smokeTests = startsFromShared(And, ArgumentValueName("smokeTests"), sharedValue)

        whenPriyaRunsTheConsolidatedTestModuleSuccessfully(modules, smokeTests)

        theConsolidatedOutputShouldShow(Then, modules, s"the module `$coreIt`", s"[$coreIt]")
      }
    }

    Rule("A `ConsolidatedTest` module that the plugin does not take is refused") {

      refusedConsolidatedTests.foreach { example =>
        Scenario(s"A build defining a `ConsolidatedTest` module that the plugin does not take fails to compile: ${example.description}") {
          Given(s"the build defines ${example.description}")

          val errors = whenPriyaCompilesTheBuild(example.compile())

          Then("the build should fail to compile")
          errors should not be empty
        }
      }

      Scenario("A `ConsolidatedTest` module that sets a thread count below 1 fails before any test runs") {
        val modules = withTheTestModuleCoreIt(SampleSuite.calculatorSuite)
        Given(s"the `ConsolidatedTest` module `${integrationTests.value}` sets a thread count of 0")
        val consolidatedTest = NamedArgumentValue(integrationTests, Consolidation.select(coreIt).P(0))

        val result = whenPriyaRunsTheConsolidatedTestModuleForItsResult(modules, consolidatedTest)

        Then(s"`${integrationTests.value}` should fail")
        result.isLeft shouldBe true

        But("no tests should run")
        modules.launcherOf(ModuleName(coreIt)).launchedWorkers shouldBe empty
      }
    }
  }

  private def theTestModuleHoldsTheLedgerTests(keyword: String => Unit): SampleJvmModules = {
    keyword(
      s"""the test module `$coreIt` holds these tests:
         |  | suite                   | test              | tag            |
         |  | `samples.LedgerWriteIt` | writes the ledger | `${slow.value}` |
         |  | `samples.LedgerReadIt`  | reads the ledger  |                |""".stripMargin
    )
    withTheTestModuleCoreIt(
      SampleSuite("LedgerWriteIt", Seq(SampleTest("writes the ledger").taggedAs(slow))),
      SampleSuite("LedgerReadIt", Seq(SampleTest("reads the ledger")))
    )
  }

  private def theBuildHasTheTestModuleCoreIt(keyword: String => Unit): SampleJvmModules = {
    keyword(s"the build has the test module `$coreIt`")
    withTheTestModuleCoreIt(SampleSuite.calculatorSuite)
  }

  private def withTheTestModuleCoreIt(suites: SampleSuite*): SampleJvmModules = {
    val modules = new SampleJvmModules
    modules.add(ModuleName(coreIt), suites)
    modules
  }

  private def theConsolidatedTestModuleSetsTheModuleSelector(keyword: String => Unit): NamedArgumentValue = {
    keyword(s"the `ConsolidatedTest` module `${integrationTests.value}` sets the module selector `$coreIt`")
    NamedArgumentValue(integrationTests, Consolidation.select(coreIt))
  }

  /** @param description what the step says the call sets */
  private def sets(keyword: String => Unit, argumentValue: NamedArgumentValue, description: String)(
      call: Arguments => Arguments
  ): NamedArgumentValue = {
    keyword(s"`${argumentValue.name.value}` sets $description")
    argumentValue.changed(call)
  }

  private def startsFromShared(keyword: String => Unit, consolidatedTestName: ArgumentValueName, sharedValue: NamedArgumentValue): NamedArgumentValue = {
    keyword(s"the `ConsolidatedTest` module `${consolidatedTestName.value}` starts from `${sharedValue.name.value}`")
    NamedArgumentValue(consolidatedTestName, sharedValue.arguments)
  }

  private def setsAnOutputArgumentThatShowsNoConsolidatedOutput(keyword: String => Unit, consolidatedTest: NamedArgumentValue): NamedArgumentValue =
    sets(keyword, consolidatedTest, "an output argument that shows no consolidated output")(_.o())

  private def whenPriyaRunsTheConsolidatedTestModuleSuccessfully(modules: SampleJvmModules, consolidatedTest: NamedArgumentValue): Unit =
    whenPriyaRunsTheConsolidatedTestModuleForItsResult(modules, consolidatedTest).left.foreach(failure => fail(s"scalatest/test failed: ${failure.message}"))

  private def whenPriyaRunsTheConsolidatedTestModuleForItsResult(
      modules: SampleJvmModules,
      consolidatedTest: NamedArgumentValue
  ): Either[TestCommandFailure, Unit] = {
    When(s"Priya runs the `ConsolidatedTest` module `${consolidatedTest.name.value}`")
    consolidatedTest.runAsConsolidatedTestOver(modules)
  }

  private def whenPriyaCompilesTheBuild(typeCheck: => List[Error]): List[Error] = {
    When("Priya compiles the build")
    typeCheck
  }

  /** @param line the line of the human-readable output, without colour or indent, that shows it */
  private def theConsolidatedOutputShouldShow(keyword: String => Unit, modules: SampleJvmModules, shown: String, line: String): Unit = {
    keyword(s"the consolidated output should show $shown")
    modules.testCommand.stdoutWithoutColourOrIndent should contain(line)
  }

  /** @param line the line of the human-readable output, without colour or indent, that would show it */
  private def theConsolidatedOutputShouldNotShow(keyword: String => Unit, modules: SampleJvmModules, notShown: String, line: String): Unit = {
    keyword(s"the consolidated output should not show $notShown")
    modules.testCommand.stdoutWithoutColourOrIndent should not contain line
  }
}
