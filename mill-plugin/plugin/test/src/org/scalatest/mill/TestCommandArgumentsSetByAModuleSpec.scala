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

  private val integrationTests: String = "integrationTests"

  private val shared: String = "shared"

  private val coreIt: String = "core.it"

  private val jsonReport: String = "reports/integration.json"

  Feature("Test command arguments set by a module") {

    Rule("A test command shortcut's class globs and framework arguments select the tests that run") {

      def givenTheBackground(): TestCommandShortcuts = {
        val shortcuts = new TestCommandShortcuts
        theTestModuleHoldsTheLedgerTests(Given, shortcuts)
        theTestCommandShortcutSetsTheModuleSelector(And, shortcuts)
        shortcuts
      }

      Scenario("A framework argument set by a test command shortcut selects the tagged tests") {
        val shortcuts = givenTheBackground()
        sets(And, shortcuts, integrationTests, "a framework argument that selects the tests tagged `samples.Slow`")(_.n("samples.Slow"))

        whenPriyaRunsTheTestCommandShortcutSuccessfully(shortcuts)

        theConsolidatedOutputShouldShow(Then, shortcuts, "the test `writes the ledger`", "- writes the ledger")
        theConsolidatedOutputShouldNotShow(But, shortcuts, "the test `reads the ledger`", "- reads the ledger")
      }

      Scenario("Class globs set by a test command shortcut select the test classes that run") {
        val shortcuts = givenTheBackground()
        sets(And, shortcuts, integrationTests, "the class glob `samples.LedgerWrite*`")(_.classes("samples.LedgerWrite*"))

        whenPriyaRunsTheTestCommandShortcutSuccessfully(shortcuts)

        theConsolidatedOutputShouldShow(Then, shortcuts, "the suite `samples.LedgerWriteIt`", "LedgerWriteIt:")
        theConsolidatedOutputShouldNotShow(But, shortcuts, "the suite `samples.LedgerReadIt`", "LedgerReadIt:")
      }
    }

    Rule("A test command shortcut's output arguments choose the test command's outputs") {

      Scenario("An output argument set by a test command shortcut writes the output it names") {
        val shortcuts = new TestCommandShortcuts
        theBuildHasTheTestModuleCoreIt(Given, shortcuts)
        theTestCommandShortcutSetsTheModuleSelector(And, shortcuts)
        sets(And, shortcuts, integrationTests, s"an output argument that writes JSON output to `$jsonReport`")(_.f(Consolidation.J, jsonReport))

        whenPriyaRunsTheTestCommandShortcutSuccessfully(shortcuts)

        Then(s"`$jsonReport` should hold the JSON output of the tests of `$coreIt`")
        shortcuts.modules.outputFiles.jsonRoot(jsonReport).moduleNodeNames shouldBe Seq(coreIt)
      }
    }

    Rule("A test command shortcut can override an argument of the argument value it starts from") {

      def givenTheBackground(): TestCommandShortcuts = {
        val shortcuts = new TestCommandShortcuts
        theBuildHasTheTestModuleCoreIt(Given, shortcuts)
        And(s"the argument value `$shared` sets the module selector `$coreIt`")
        shortcuts.define(shared, Consolidation.select(coreIt))
        sets(And, shortcuts, shared, "an output argument that shows human-readable output")(_.o(Consolidation.H))
        shortcuts
      }

      Scenario("A later stdout output argument replaces the one the shortcut starts from") {
        val shortcuts = givenTheBackground()
        startsFromShared(And, shortcuts, integrationTests)
        setsAnOutputArgumentThatShowsNoConsolidatedOutput(And, shortcuts)

        whenPriyaRunsTheTestCommandShortcutSuccessfully(shortcuts)

        Then("the consolidated output should not be shown")
        shortcuts.modules.testCommand.stdout shouldBe empty
      }

      Scenario("A test command shortcut leaves the argument value it starts from unchanged") {
        val shortcuts = givenTheBackground()
        startsFromShared(And, shortcuts, integrationTests)
        setsAnOutputArgumentThatShowsNoConsolidatedOutput(And, shortcuts)
        startsFromShared(And, shortcuts, "smokeTests")

        whenPriyaRunsTheTestCommandShortcutSuccessfully(shortcuts, "smokeTests")

        theConsolidatedOutputShouldShow(Then, shortcuts, s"the module `$coreIt`", s"[$coreIt]")
      }
    }

    Rule("A test command shortcut that the plugin does not take is refused") {

      Scenario("A build defining a test command shortcut with an output argument that shows JSON output fails to compile") {
        Given("the build defines a test command shortcut with an output argument that shows JSON output")

        val errors = whenPriyaCompilesTheBuild(typeCheckErrors("""Scalatest.Consolidation.select("core.it").o(Scalatest.Consolidation.J)"""))

        theBuildShouldFailToCompile(errors)
      }

      Scenario("A build defining a test command shortcut with an output argument that writes JSON output without colour fails to compile") {
        Given(s"the build defines a test command shortcut with an output argument that writes JSON output without colour to `$jsonReport`")

        val errors = whenPriyaCompilesTheBuild(
          typeCheckErrors("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.J.w, "reports/integration.json")""")
        )

        theBuildShouldFailToCompile(errors)
      }

      Scenario("A build defining a test command shortcut that selects a module that is not a test module fails to compile") {
        Given("the build defines a test command shortcut that selects the module `core`, which is not a test module, by its reference in the build")

        val errors = whenPriyaCompilesTheBuild(typeCheckErrors("""{
          val core: mill.javalib.JavaModule = ???
          Scalatest.Consolidation.select(core)
        }"""))

        theBuildShouldFailToCompile(errors)
      }

      Scenario("A test command shortcut that sets a thread count below 1 fails before any test runs") {
        val shortcuts = new TestCommandShortcuts
        addCoreIt(shortcuts)
        Given(s"the test command shortcut `$integrationTests` sets a thread count of 0")
        shortcuts.define(integrationTests, Consolidation.select(coreIt).P(0))

        val result = whenPriyaRunsTheTestCommandShortcutForItsResult(shortcuts, integrationTests)

        Then("the test command should fail")
        result.isLeft shouldBe true

        But("no tests should run")
        shortcuts.modules.launcherOf(ModuleName(coreIt)).launchedWorkers shouldBe empty
      }
    }
  }

  private def theTestModuleHoldsTheLedgerTests(keyword: String => Unit, shortcuts: TestCommandShortcuts): Unit = {
    keyword(
      s"""the test module `$coreIt` holds these tests:
         |  | suite                   | test              | tag            |
         |  | `samples.LedgerWriteIt` | writes the ledger | `samples.Slow` |
         |  | `samples.LedgerReadIt`  | reads the ledger  |                |""".stripMargin
    )
    shortcuts.modules.add(
      ModuleName(coreIt),
      Seq(
        SampleSuite("LedgerWriteIt", Seq(SampleTest("writes the ledger").taggedAs("samples.Slow"))),
        SampleSuite("LedgerReadIt", Seq(SampleTest("reads the ledger")))
      )
    )
  }

  private def theBuildHasTheTestModuleCoreIt(keyword: String => Unit, shortcuts: TestCommandShortcuts): Unit = {
    keyword(s"the build has the test module `$coreIt`")
    addCoreIt(shortcuts)
  }

  private def addCoreIt(shortcuts: TestCommandShortcuts): Unit = shortcuts.modules.add(ModuleName(coreIt), Seq(SampleSuite.calculatorSuite))

  private def theTestCommandShortcutSetsTheModuleSelector(keyword: String => Unit, shortcuts: TestCommandShortcuts): Unit = {
    keyword(s"the test command shortcut `$integrationTests` sets the module selector `$coreIt`")
    shortcuts.define(integrationTests, Consolidation.select(coreIt))
  }

  /** @param description what the step says the call sets */
  private def sets(keyword: String => Unit, shortcuts: TestCommandShortcuts, name: String, description: String)(call: Arguments => Arguments): Unit = {
    keyword(s"`$name` sets $description")
    shortcuts.change(name)(call)
  }

  private def startsFromShared(keyword: String => Unit, shortcuts: TestCommandShortcuts, shortcut: String): Unit = {
    keyword(s"the test command shortcut `$shortcut` starts from `$shared`")
    shortcuts.define(shortcut, shortcuts.argumentValue(shared))
  }

  private def setsAnOutputArgumentThatShowsNoConsolidatedOutput(keyword: String => Unit, shortcuts: TestCommandShortcuts): Unit =
    sets(keyword, shortcuts, integrationTests, "an output argument that shows no consolidated output")(_.o())

  private def whenPriyaRunsTheTestCommandShortcutSuccessfully(shortcuts: TestCommandShortcuts, shortcut: String = integrationTests): Unit =
    whenPriyaRunsTheTestCommandShortcutForItsResult(shortcuts, shortcut).left.foreach(failure => fail(s"the test command failed: ${failure.message}"))

  private def whenPriyaRunsTheTestCommandShortcutForItsResult(shortcuts: TestCommandShortcuts, shortcut: String): Either[TestCommandFailure, Unit] = {
    When(s"Priya runs the test command shortcut `$shortcut`")
    shortcuts.run(shortcut)
  }

  private def whenPriyaCompilesTheBuild(typeCheck: => List[Error]): List[Error] = {
    When("Priya compiles the build")
    typeCheck
  }

  private def theBuildShouldFailToCompile(errors: List[Error]): Unit = {
    Then("the build should fail to compile")
    errors should not be empty
  }

  /** @param line the line of the human-readable output, without colour or indent, that shows it */
  private def theConsolidatedOutputShouldShow(keyword: String => Unit, shortcuts: TestCommandShortcuts, shown: String, line: String): Unit = {
    keyword(s"the consolidated output should show $shown")
    shortcuts.modules.testCommand.stdoutWithoutColourOrIndent should contain(line)
  }

  /** @param line the line of the human-readable output, without colour or indent, that would show it */
  private def theConsolidatedOutputShouldNotShow(keyword: String => Unit, shortcuts: TestCommandShortcuts, notShown: String, line: String): Unit = {
    keyword(s"the consolidated output should not show $notShown")
    shortcuts.modules.testCommand.stdoutWithoutColourOrIndent should not contain line
  }
}
