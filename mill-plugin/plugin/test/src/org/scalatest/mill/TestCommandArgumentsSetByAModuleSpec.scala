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

  private final case class RefusedShortcut(description: String, compile: () => List[Error])

  private val refusedShortcuts: Seq[RefusedShortcut] = Seq(
    RefusedShortcut(
      "a test command shortcut with an output argument that shows JSON output",
      () => typeCheckErrors("""Scalatest.Consolidation.select("core.it").o(Scalatest.Consolidation.J)""")
    ),
    RefusedShortcut(
      s"a test command shortcut with an output argument that writes JSON output without colour to `$jsonReport`",
      () => typeCheckErrors("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.J.w, "reports/integration.json")""")
    ),
    RefusedShortcut(
      "a test command shortcut that selects the module `core`, which is not a test module, by its reference in the build",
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

  Feature("Test command arguments set by a module") {

    Rule("A test command shortcut's class globs and framework arguments select the tests that run") {

      def givenTheBackground(): (SampleJvmModules, NamedArgumentValue) = {
        val modules = theTestModuleHoldsTheLedgerTests(Given)
        (modules, theTestCommandShortcutSetsTheModuleSelector(And))
      }

      Scenario("A framework argument set by a test command shortcut selects the tagged tests") {
        val (modules, selectingCoreIt) = givenTheBackground()
        val shortcut = sets(And, selectingCoreIt, s"a framework argument that selects the tests tagged `${slow.value}`")(_.n(slow.value))

        whenPriyaRunsTheTestCommandShortcutSuccessfully(modules, shortcut)

        theConsolidatedOutputShouldShow(Then, modules, "the test `writes the ledger`", "- writes the ledger")
        theConsolidatedOutputShouldNotShow(But, modules, "the test `reads the ledger`", "- reads the ledger")
      }

      Scenario("Class globs set by a test command shortcut select the test classes that run") {
        val (modules, selectingCoreIt) = givenTheBackground()
        val shortcut = sets(And, selectingCoreIt, "the class glob `samples.LedgerWrite*`")(_.classes("samples.LedgerWrite*"))

        whenPriyaRunsTheTestCommandShortcutSuccessfully(modules, shortcut)

        theConsolidatedOutputShouldShow(Then, modules, "the suite `samples.LedgerWriteIt`", "LedgerWriteIt:")
        theConsolidatedOutputShouldNotShow(But, modules, "the suite `samples.LedgerReadIt`", "LedgerReadIt:")
      }
    }

    Rule("A test command shortcut's output arguments choose the test command's outputs") {

      Scenario("An output argument set by a test command shortcut writes the output it names") {
        val modules = theBuildHasTheTestModuleCoreIt(Given)
        val selectingCoreIt = theTestCommandShortcutSetsTheModuleSelector(And)
        val shortcut = sets(And, selectingCoreIt, s"an output argument that writes JSON output to `$jsonReport`")(_.f(Consolidation.J, jsonReport))

        whenPriyaRunsTheTestCommandShortcutSuccessfully(modules, shortcut)

        Then(s"`$jsonReport` should hold the JSON output of the tests of `$coreIt`")
        modules.outputFiles.jsonRoot(jsonReport).moduleNodeNames shouldBe Seq(coreIt)
      }
    }

    Rule("A test command shortcut can override an argument of the argument value it starts from") {

      def givenTheBackground(): (SampleJvmModules, NamedArgumentValue) = {
        val modules = theBuildHasTheTestModuleCoreIt(Given)
        And(s"the argument value `${shared.value}` sets the module selector `$coreIt`")
        val sharedValue = NamedArgumentValue(shared, Consolidation.select(coreIt))
        (modules, sets(And, sharedValue, "an output argument that shows human-readable output")(_.o(Consolidation.H)))
      }

      Scenario("A later stdout output argument replaces the one the shortcut starts from") {
        val (modules, sharedValue) = givenTheBackground()
        val shortcut = setsAnOutputArgumentThatShowsNoConsolidatedOutput(And, startsFromShared(And, integrationTests, sharedValue))

        whenPriyaRunsTheTestCommandShortcutSuccessfully(modules, shortcut)

        Then("the consolidated output should not be shown")
        modules.testCommand.stdout shouldBe empty
      }

      Scenario("A test command shortcut leaves the argument value it starts from unchanged") {
        val (modules, sharedValue) = givenTheBackground()
        setsAnOutputArgumentThatShowsNoConsolidatedOutput(And, startsFromShared(And, integrationTests, sharedValue))
        val smokeTests = startsFromShared(And, ArgumentValueName("smokeTests"), sharedValue)

        whenPriyaRunsTheTestCommandShortcutSuccessfully(modules, smokeTests)

        theConsolidatedOutputShouldShow(Then, modules, s"the module `$coreIt`", s"[$coreIt]")
      }
    }

    Rule("A test command shortcut that the plugin does not take is refused") {

      refusedShortcuts.foreach { example =>
        Scenario(s"A build defining a test command shortcut that the plugin does not take fails to compile: ${example.description}") {
          Given(s"the build defines ${example.description}")

          val errors = whenPriyaCompilesTheBuild(example.compile())

          Then("the build should fail to compile")
          errors should not be empty
        }
      }

      Scenario("A test command shortcut that sets a thread count below 1 fails before any test runs") {
        val modules = withTheTestModuleCoreIt(SampleSuite.calculatorSuite)
        Given(s"the test command shortcut `${integrationTests.value}` sets a thread count of 0")
        val shortcut = NamedArgumentValue(integrationTests, Consolidation.select(coreIt).P(0))

        val result = whenPriyaRunsTheTestCommandShortcutForItsResult(modules, shortcut)

        Then("the test command should fail")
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

  private def theTestCommandShortcutSetsTheModuleSelector(keyword: String => Unit): NamedArgumentValue = {
    keyword(s"the test command shortcut `${integrationTests.value}` sets the module selector `$coreIt`")
    NamedArgumentValue(integrationTests, Consolidation.select(coreIt))
  }

  /** @param description what the step says the call sets */
  private def sets(keyword: String => Unit, argumentValue: NamedArgumentValue, description: String)(
      call: Arguments => Arguments
  ): NamedArgumentValue = {
    keyword(s"`${argumentValue.name.value}` sets $description")
    argumentValue.changed(call)
  }

  private def startsFromShared(keyword: String => Unit, shortcutName: ArgumentValueName, sharedValue: NamedArgumentValue): NamedArgumentValue = {
    keyword(s"the test command shortcut `${shortcutName.value}` starts from `${sharedValue.name.value}`")
    NamedArgumentValue(shortcutName, sharedValue.arguments)
  }

  private def setsAnOutputArgumentThatShowsNoConsolidatedOutput(keyword: String => Unit, shortcut: NamedArgumentValue): NamedArgumentValue =
    sets(keyword, shortcut, "an output argument that shows no consolidated output")(_.o())

  private def whenPriyaRunsTheTestCommandShortcutSuccessfully(modules: SampleJvmModules, shortcut: NamedArgumentValue): Unit =
    whenPriyaRunsTheTestCommandShortcutForItsResult(modules, shortcut).left.foreach(failure => fail(s"the test command failed: ${failure.message}"))

  private def whenPriyaRunsTheTestCommandShortcutForItsResult(
      modules: SampleJvmModules,
      shortcut: NamedArgumentValue
  ): Either[TestCommandFailure, Unit] = {
    When(s"Priya runs the test command shortcut `${shortcut.name.value}`")
    shortcut.runAsShortcutOver(modules)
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
