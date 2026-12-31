package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.ConsolidatedTest

@ConsolidatedTest
final class ConsolidatedTestSpec(compileOfNonCompilingDefinitions: => CompileOfNonCompilingDefinitions)
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with SharedFixtureBuilds
    with NonCompilingConsolidatedTestBuilds {

  private val consolidatedTestFolder: os.SubPath = os.sub / "out" / integrationTests.value

  private val jsonReport: os.SubPath = os.sub / "reports" / "integration.json"

  private final case class FixtureTestModule(name: ModuleName, reference: ModuleReference)

  private val coreTest: FixtureTestModule = FixtureTestModule(ModuleName("core.test"), ModuleReference("core.test"))

  private val coreIt: FixtureTestModule = FixtureTestModule(ModuleName("core.it"), ModuleReference("core.it"))

  private val utilIt: FixtureTestModule = FixtureTestModule(ModuleName("util.it"), ModuleReference("build.util.it"))

  private val sharedBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.consolidatedTest,
      WorkspaceReset.nothingAt(
        os.sub / "reports",
        consolidatedTestFolder,
        // `mill __.testForked` leaves its workers' files here, which would read as tests that a later scenario ran.
        os.sub / "out" / "core" / "test" / "testForked.dest",
        os.sub / "out" / "core" / "it" / "testForked.dest",
        os.sub / "out" / "util" / "it" / "testForked.dest"
      )
    )(_ => ())

  private final case class NonCompilingConsolidatedTest(description: String, definition: NonCompilingConsolidatedTestDefinition)

  private val nonCompilingConsolidatedTests: Seq[NonCompilingConsolidatedTest] = Seq(
    NonCompilingConsolidatedTest("a test module that also extends `ConsolidatedTest`", NonCompilingConsolidatedTestDefinition.TestModuleTraitBeforeTheConsolidatedTestTrait),
    NonCompilingConsolidatedTest("a `ConsolidatedTest` module with a command named `consolidated` that takes no parameters", NonCompilingConsolidatedTestDefinition.CommandNamedConsolidatedWithoutParameters)
  )

  private final case class OutputWithoutPath(reporter: OutputReporter, file: os.SubPath, shouldHoldTheOutputOfCoreIt: os.Path => Unit)

  private val outputsWithoutPath: Seq[OutputWithoutPath] = Seq(
    OutputWithoutPath(OutputReporter.Json, os.sub / "consolidated.json", file => JsonNode.read(file).contents.map(_.name) shouldBe Seq("core.it")),
    OutputWithoutPath(
      OutputReporter.HumanReadable,
      os.sub / "consolidated.txt",
      file => new HumanReadableOutputFile(file).trimmedUncolouredLines.take(3) shouldBe Seq("[core.it]", "LedgerIt:", "- writes the ledger")
    )
  )

  Feature("Arguments of `scalatest/test` set by a module") {

    Rule("A mill command naming only a `ConsolidatedTest` module runs `scalatest/test`") {

      def givenTheBackground(build: FixtureBuild): Unit = {
        givenTheBuildHasTheTestModules(coreTest, coreIt, utilIt)
        andTheConsolidatedTestModuleSetsTheModuleSelectors(build, coreIt, utilIt)
      }

      Scenario("A mill command naming only a `ConsolidatedTest` module runs the tests of the modules its module selectors select") {
        sharedBuild.use { build =>
          givenTheBackground(build)
          And("no test module's definition names the plugin")
          all(fixtureMillFiles(build).map(os.read)) should not include "org.scalatest.mill"

          When(s"Priya runs `mill $integrationTests`")
          val result = build.runMill(integrationTests.value)

          withClue(result.debugString) {
            Then("the consolidated output should show the modules `core.it` and `util.it`")
            result.moduleLines should contain allOf ("[core.it]", "[util.it]")

            But("the consolidated output should not show the module `core.test`")
            result.moduleLines should not contain "[core.test]"
          }
        }
      }

      Scenario("A mill command naming a `ConsolidatedTest` module with a further argument fails") {
        sharedBuild.use { build =>
          givenTheBackground(build)

          val result = whenPriyaRunsTheConsolidatedTestModuleWithAFurtherArgument(build, coreTest.name.value)

          Then("the mill command should fail")
          shouldFail(result)

          But("no tests should run")
          withClue(result.debugString) {
            build.anyTestWorkerStarted shouldBe false
          }
        }
      }
    }

    Rule("A `ConsolidatedTest` module's output arguments choose the outputs of `scalatest/test`") {

      outputsWithoutPath.foreach { example =>
        Scenario(s"An output argument without a path, set by a `ConsolidatedTest` module, writes its output in that `ConsolidatedTest` module's own folder: ${example.reporter.outputName}") {
          sharedBuild.use { build =>
            givenTheBuildHasTheTestModules(coreIt)
            val consolidatedTest = andTheConsolidatedTestModuleSetsTheModuleSelectors(build, coreIt)
            And(s"`$integrationTests` sets an output argument that writes ${example.reporter.outputName} without naming its file")
            consolidatedTest.add(OutputArgument.withoutPath(example.reporter))

            val result = whenPriyaRunsTheConsolidatedTestModuleSuccessfully(build)

            val file = consolidatedTestFolder / example.file
            withClue(result.debugString) {
              Then(s"`$file` should hold the ${example.reporter.outputName} of the tests of `core.it`")
              example.shouldHoldTheOutputOfCoreIt(build.workspace / file)
            }
          }
        }
      }
    }

    Rule("`scalatest/test` run by a `ConsolidatedTest` module keeps its module directories in that module's own folder") {

      Scenario("`scalatest/test` run by a `ConsolidatedTest` module keeps a selected test module's directory under the `ConsolidatedTest` module's own folder") {
        sharedBuild.use { build =>
          givenTheBuildHasTheTestModules(coreIt)
          andTheConsolidatedTestModuleSetsTheModuleSelectors(build, coreIt)

          val result = whenPriyaRunsTheConsolidatedTestModuleSuccessfully(build)

          val moduleDirectory = consolidatedTestFolder / "runScalatest.dest" / coreIt.name.value
          withClue(result.debugString) {
            Then(s"the module directory of `core.it` should be `$moduleDirectory`")
            moduleDirectoriesOf(build, coreIt.name) shouldBe Set(moduleDirectory)
          }
        }
      }
    }

    Rule("A `ConsolidatedTest` module that the plugin does not take fails to compile, or fails before any test runs") {

      nonCompilingConsolidatedTests.foreach { example =>
        Scenario(s"A build defining a `ConsolidatedTest` module that the plugin does not take fails to compile: ${example.description}") {
          Given(s"the build defines ${example.description}")

          When("Priya compiles the build")
          val compile = compileOfNonCompilingDefinitions

          Then("the build should fail to compile")
          shouldFailToCompile(compile, example.definition)
        }
      }
    }

    Rule("Mill's test tasks do not run `scalatest/test` through a `ConsolidatedTest` module") {

      Scenario("Mill's test tasks, run across the build, leave a `ConsolidatedTest` module's output unwritten", AreaTag.MillCoexistence) {
        sharedBuild.use { build =>
          givenTheBuildHasTheTestModules(coreIt)
          And(s"the `ConsolidatedTest` module `$integrationTests` sets an output argument that writes JSON output to `$jsonReport`")
          defineConsolidatedTest(build, integrationTests, coreIt.reference).add(OutputArgument.to(OutputReporter.Json, jsonReport))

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

  private def nounAndNames(noun: String, modules: Seq[FixtureTestModule]): String = {
    val nouns = if (modules.size == 1) noun else s"${noun}s"
    s"$nouns ${EnglishList.of(modules.map(module => s"`${module.name.value}`"))}"
  }

  private def givenTheBuildHasTheTestModules(modules: FixtureTestModule*): Unit =
    Given(s"the build has the ${nounAndNames("test module", modules)}")

  private def andTheConsolidatedTestModuleSetsTheModuleSelectors(
      build: FixtureBuild,
      firstModule: FixtureTestModule,
      otherModules: FixtureTestModule*
  ): ConsolidatedTestDefinition = {
    And(s"the `ConsolidatedTest` module `$integrationTests` sets the ${nounAndNames("module selector", firstModule +: otherModules)}")
    defineConsolidatedTest(build, integrationTests, firstModule.reference, otherModules.map(_.reference)*)
  }

  private def whenPriyaRunsTheConsolidatedTestModuleSuccessfully(build: FixtureBuild): MillCommandResult = {
    When(s"Priya runs the `ConsolidatedTest` module `$integrationTests`")
    val result = build.runMill(integrationTests.value)
    shouldSucceed(result)
    result
  }

  private def whenPriyaRunsTheConsolidatedTestModuleWithAFurtherArgument(build: FixtureBuild, argument: String): MillCommandResult = {
    When(s"Priya runs `mill $integrationTests $argument`")
    val result = build.runMill(integrationTests.value, argument)
    shouldReportTheFurtherArgumentAsUnknown(result, argument)
    result
  }
}
