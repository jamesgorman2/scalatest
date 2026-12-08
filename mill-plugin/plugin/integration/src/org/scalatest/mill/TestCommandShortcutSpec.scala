package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with TestCommandShortcutBuilds
    with SharedFixtureBuilds {

  private val integrationTests: String = "integrationTests"

  private val shortcutFolder: os.SubPath = os.sub / "out" / integrationTests

  private val jsonReport: os.SubPath = os.sub / "reports" / "integration.json"

  private val selectingCoreIt: String = "Consolidation.select(core.it)"

  private val sharedBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.testCommandShortcut,
      WorkspaceReset.nothingAt(
        os.sub / "reports",
        shortcutFolder,
        // `mill __.testForked` leaves its workers' files here, which would read as tests that a later scenario ran.
        os.sub / "out" / "core" / "test" / "testForked.dest",
        os.sub / "out" / "core" / "it" / "testForked.dest",
        os.sub / "out" / "util" / "it" / "testForked.dest"
      )
    )(_ => ())

  private final case class OutputWithoutPath(output: String, letters: String, file: String, shouldHoldTheOutputOfCoreIt: os.Path => Unit)

  private val outputsWithoutPath: Seq[OutputWithoutPath] = Seq(
    OutputWithoutPath("JSON output", "J", "consolidated.json", file => JsonNode.read(file).contents.map(_.name) shouldBe Seq("core.it")),
    OutputWithoutPath(
      "human-readable output",
      "H",
      "consolidated.txt",
      file => new HumanReadableOutputFile(file).trimmedUncolouredLines.take(3) shouldBe Seq("[core.it]", "LedgerIt:", "- writes the ledger")
    )
  )

  Feature("Test command arguments set by a module") {

    Rule("A mill command naming only a test command shortcut runs the test command") {

      def givenTheBackground(build: FixtureBuild): Unit = {
        Given("the build has the test modules `core.test`, `core.it` and `util.it`")
        And(s"the test command shortcut `$integrationTests` sets the module selectors `core.it` and `util.it`")
        defineShortcut(build, integrationTests, "Consolidation.select(core.it, build.util.it)")
      }

      Scenario("A mill command naming only a test command shortcut runs the tests of the modules its module selectors select") {
        sharedBuild.use { build =>
          givenTheBackground(build)
          And("no test module's definition names the plugin")
          all(fixtureMillFiles(build).map(os.read)) should not include "org.scalatest.mill"

          When(s"Priya runs `mill $integrationTests`")
          val result = runMill(build, integrationTests)

          withClue(result.debugString) {
            Then("the consolidated output should show the modules `core.it` and `util.it`")
            moduleLines(result) should contain allOf ("[core.it]", "[util.it]")

            But("the consolidated output should not show the module `core.test`")
            moduleLines(result) should not contain "[core.test]"
          }
        }
      }

      Scenario("A mill command naming a test command shortcut with a further argument fails") {
        sharedBuild.use { build =>
          givenTheBackground(build)

          When(s"Priya runs `mill $integrationTests core.test`")
          val result = runMill(build, integrationTests, "core.test")

          Then("the mill command should fail")
          shouldFail(result)

          But("no tests should run")
          withClue(result.debugString) {
            build.anyTestWorkerStarted shouldBe false
          }
        }
      }
    }

    Rule("A test command shortcut's output arguments choose the test command's outputs") {

      outputsWithoutPath.foreach { example =>
        Scenario(s"An output argument set by a test command shortcut without a path writes its output in the shortcut's own folder: ${example.output}") {
          sharedBuild.use { build =>
            givenTheBuildHasTheTestModuleCoreIt()
            andTheShortcutSetsTheModuleSelectorCoreIt()
            And(s"`$integrationTests` sets an output argument that writes ${example.output} without naming its file")
            defineShortcut(build, integrationTests, s"$selectingCoreIt.f(Consolidation.${example.letters})")

            whenPriyaRunsTheTestCommandShortcutSuccessfully(build)

            val file = shortcutFolder / example.file
            Then(s"`$file` should hold the ${example.output} of the tests of `core.it`")
            example.shouldHoldTheOutputOfCoreIt(build.workspace / file)
          }
        }
      }
    }

    Rule("A test command shortcut's test command keeps its module folders in the shortcut's own folder") {

      Scenario("A test command shortcut's test command keeps a selected module's folder under the shortcut's own folder") {
        sharedBuild.use { build =>
          givenTheBuildHasTheTestModuleCoreIt()
          andTheShortcutSetsTheModuleSelectorCoreIt()
          defineShortcut(build, integrationTests, selectingCoreIt)

          whenPriyaRunsTheTestCommandShortcutSuccessfully(build)

          val moduleFolder = shortcutFolder / "modules" / "core.it"
          Then(s"the module folder of `core.it` should be `$moduleFolder`")
          // The test command writes each worker's event log in the module folder.
          val eventLogFiles = build.eventLogFiles
          eventLogFiles should not be empty
          eventLogFiles.filterNot(_.startsWith(build.workspace / moduleFolder)) shouldBe empty
        }
      }
    }

    Rule("Mill's test tasks do not run a test command shortcut's test command") {

      Scenario("Mill's test tasks, run across the build, leave a test command shortcut's output unwritten", AreaTag.MillCoexistence) {
        sharedBuild.use { build =>
          givenTheBuildHasTheTestModuleCoreIt()
          And(s"the test command shortcut `$integrationTests` sets an output argument that writes JSON output to `$jsonReport`")
          defineShortcut(build, integrationTests, s"""$selectingCoreIt.f(Consolidation.J, "$jsonReport")""")

          When("Priya runs `mill __.testForked`")
          val result = runMill(build, "__.testForked")

          withClue(result.debugString) {
            Then("Mill should run the tests of `core.it`")
            shouldSucceed(result)
            testsMillRan(build, os.sub / "core" / "it") should contain("writes the ledger")

            But(s"`$jsonReport` should not exist")
            os.exists(build.workspace / jsonReport) shouldBe false
          }
        }
      }
    }
  }

  private def moduleLines(result: TestCommandResult): Seq[String] = result.treeLines.filter(_.startsWith("["))

  private def testsMillRan(build: FixtureBuild, module: os.SubPath): Seq[String] =
    ujson.read(os.read(build.workspace / "out" / module / "testForked.json"))("value")("results").arr.toSeq.map(_("selector").str)

  private def fixtureMillFiles(build: FixtureBuild): Seq[os.Path] = os.walk(build.fixtureSource).filter(_.ext == "mill")

  private def givenTheBuildHasTheTestModuleCoreIt(): Unit = Given("the build has the test module `core.it`")

  private def andTheShortcutSetsTheModuleSelectorCoreIt(): Unit = And(s"the test command shortcut `$integrationTests` sets the module selector `core.it`")

  private def whenPriyaRunsTheTestCommandShortcutSuccessfully(build: FixtureBuild): Unit = {
    When(s"Priya runs the test command shortcut `$integrationTests`")
    shouldSucceed(runMill(build, integrationTests))
  }
}
