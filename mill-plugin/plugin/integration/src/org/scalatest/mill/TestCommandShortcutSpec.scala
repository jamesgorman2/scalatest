package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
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

  private final case class FixtureTestModule(name: ModuleName, reference: ModuleReference)

  private val coreTest: FixtureTestModule = FixtureTestModule(ModuleName("core.test"), ModuleReference("core.test"))

  private val coreIt: FixtureTestModule = FixtureTestModule(ModuleName("core.it"), ModuleReference("core.it"))

  private val utilIt: FixtureTestModule = FixtureTestModule(ModuleName("util.it"), ModuleReference("build.util.it"))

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

  private final case class OutputWithoutPath(output: String, letters: String, file: os.SubPath, shouldHoldTheOutputOfCoreIt: os.Path => Unit)

  private val outputsWithoutPath: Seq[OutputWithoutPath] = Seq(
    OutputWithoutPath("JSON output", "J", os.sub / "consolidated.json", file => JsonNode.read(file).contents.map(_.name) shouldBe Seq("core.it")),
    OutputWithoutPath(
      "human-readable output",
      "H",
      os.sub / "consolidated.txt",
      file => new HumanReadableOutputFile(file).trimmedUncolouredLines.take(3) shouldBe Seq("[core.it]", "LedgerIt:", "- writes the ledger")
    )
  )

  Feature("Test command arguments set by a module") {

    Rule("A mill command naming only a test command shortcut runs the test command") {

      def givenTheBackground(build: FixtureBuild): Unit = {
        givenTheBuildHasTheTestModules(coreTest, coreIt, utilIt)
        andTheShortcutSetsTheModuleSelectors(build, coreIt, utilIt)
      }

      Scenario("A mill command naming only a test command shortcut runs the tests of the modules its module selectors select") {
        sharedBuild.use { build =>
          givenTheBackground(build)
          And("no test module's definition names the plugin")
          all(fixtureMillFiles(build).map(os.read)) should not include "org.scalatest.mill"

          When(s"Priya runs `mill $integrationTests`")
          val result = build.runMill(integrationTests)

          withClue(result.debugString) {
            Then("the consolidated output should show the modules `core.it` and `util.it`")
            result.moduleLines should contain allOf ("[core.it]", "[util.it]")

            But("the consolidated output should not show the module `core.test`")
            result.moduleLines should not contain "[core.test]"
          }
        }
      }

      Scenario("A mill command naming a test command shortcut with a further argument fails") {
        sharedBuild.use { build =>
          givenTheBackground(build)

          val result = whenPriyaRunsTheTestCommandShortcutWithAFurtherArgument(build, coreTest.name.value)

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
            givenTheBuildHasTheTestModules(coreIt)
            val shortcut = andTheShortcutSetsTheModuleSelectors(build, coreIt)
            And(s"`$integrationTests` sets an output argument that writes ${example.output} without naming its file")
            shortcut.addOutputArgumentWithoutPath(example.letters)

            val result = whenPriyaRunsTheTestCommandShortcutSuccessfully(build)

            val file = shortcutFolder / example.file
            withClue(result.debugString) {
              Then(s"`$file` should hold the ${example.output} of the tests of `core.it`")
              example.shouldHoldTheOutputOfCoreIt(build.workspace / file)
            }
          }
        }
      }
    }

    Rule("A test command shortcut's test command keeps its module folders in the shortcut's own folder") {

      Scenario("A test command shortcut's test command keeps a selected module's folder under the shortcut's own folder") {
        sharedBuild.use { build =>
          givenTheBuildHasTheTestModules(coreIt)
          andTheShortcutSetsTheModuleSelectors(build, coreIt)

          val result = whenPriyaRunsTheTestCommandShortcutSuccessfully(build)

          val moduleFolder = shortcutFolder / "modules" / coreIt.name.value
          withClue(result.debugString) {
            Then(s"the module folder of `core.it` should be `$moduleFolder`")
            moduleFoldersOf(build, coreIt.name) shouldBe Set(moduleFolder)
          }
        }
      }
    }

    Rule("Mill's test tasks do not run a test command shortcut's test command") {

      Scenario("Mill's test tasks, run across the build, leave a test command shortcut's output unwritten", AreaTag.MillCoexistence) {
        sharedBuild.use { build =>
          givenTheBuildHasTheTestModules(coreIt)
          And(s"the test command shortcut `$integrationTests` sets an output argument that writes JSON output to `$jsonReport`")
          defineShortcut(build, integrationTests, s"""${selecting(coreIt)}.f(Consolidation.J, "$jsonReport")""")

          When("Priya runs `mill __.testForked`")
          val result = build.runMill("__.testForked")

          withClue(result.debugString) {
            Then("Mill should run the tests of `core.it`")
            result.consoleText should include("- writes the ledger")

            But(s"`$jsonReport` should not exist")
            os.exists(build.workspace / jsonReport) shouldBe false
          }
        }
      }
    }
  }

  private def fixtureMillFiles(build: FixtureBuild): Seq[os.Path] = os.walk(build.fixtureSource).filter(_.ext == "mill")

  private def selecting(modules: FixtureTestModule*): String = s"Consolidation.select(${modules.map(_.reference.code).mkString(", ")})"

  private def nounAndNames(noun: String, modules: Seq[FixtureTestModule]): String = {
    val nouns = if (modules.size == 1) noun else s"${noun}s"
    s"$nouns ${EnglishList.of(modules.map(module => s"`${module.name.value}`"))}"
  }

  private def givenTheBuildHasTheTestModules(modules: FixtureTestModule*): Unit =
    Given(s"the build has the ${nounAndNames("test module", modules)}")

  private def andTheShortcutSetsTheModuleSelectors(build: FixtureBuild, modules: FixtureTestModule*): TestCommandShortcutDefinition = {
    And(s"the test command shortcut `$integrationTests` sets the ${nounAndNames("module selector", modules)}")
    defineShortcut(build, integrationTests, selecting(modules*))
  }

  private def whenPriyaRunsTheTestCommandShortcutSuccessfully(build: FixtureBuild): TestCommandResult = {
    When(s"Priya runs the test command shortcut `$integrationTests`")
    val result = build.runMill(integrationTests)
    shouldSucceed(result)
    result
  }

  private def whenPriyaRunsTheTestCommandShortcutWithAFurtherArgument(build: FixtureBuild, argument: String): TestCommandResult = {
    When(s"Priya runs `mill $integrationTests $argument`")
    val result = build.runMill(integrationTests, argument)
    // Mill rejects the argument against the run command's signature only once the build compiles and the shortcut
    // resolves to the run command.
    withClue(result.debugString) {
      result.consoleText should (include(s"Unknown argument: \"$argument\"") and include("Expected Signature: runTestCommand"))
    }
    result
  }
}
