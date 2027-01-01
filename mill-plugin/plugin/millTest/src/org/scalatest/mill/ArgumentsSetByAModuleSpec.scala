package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import scala.compiletime.testing.Error
import scala.compiletime.testing.typeCheckErrors

final class ArgumentsSetByAModuleSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with ScalatestCommandInvocationSteps
    with InMemoryBuildSteps {

  private val integrationTests: ArgumentValueName = ArgumentValueName("integrationTests")

  private val shared: ArgumentValueName = ArgumentValueName("shared")

  private val coreIt: String = "core.it"

  private val inMemoryCoreIt: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName(coreIt), TestClassName("core.LedgerIt"))

  private val inMemoryWebIt: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("web.it"), TestClassName("web.PageIt"))

  private val slow: String = "samples.Slow"

  private val jsonReport: String = "reports/integration.json"

  private final case class NonCompilingConsolidatedTest(description: String, compile: () => List[Error])

  private val nonCompilingConsolidatedTests: Seq[NonCompilingConsolidatedTest] = Seq(
    NonCompilingConsolidatedTest(
      "a `ConsolidatedTest` module with an output argument that shows JSON output",
      () => typeCheckErrors("""Scalatest.Consolidation.select("core.it").o(Scalatest.Consolidation.J)""")
    ),
    NonCompilingConsolidatedTest(
      s"a `ConsolidatedTest` module with an output argument that writes JSON output without colour to `$jsonReport`",
      () => typeCheckErrors("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.J.w, "reports/integration.json")""")
    ),
    NonCompilingConsolidatedTest(
      "a `ConsolidatedTest` module that selects the module `core`, which is not a test module, by its reference in the build",
      () => {
        // The same call compiles when given a test module, so the build fails to compile because `core` is not a test
        // module.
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

    Rule("A `ConsolidatedTest` module's test arguments select the tests that run") {

      def givenTheBackground(world: ScalatestCommandWorld): NamedArgumentValue = {
        theTestModuleHoldsTheLedgerTests(Given, world)
        theConsolidatedTestModuleSetsTheModuleSelector(And)
      }

      Scenario("A test argument set by a `ConsolidatedTest` module selects the tagged tests") {
        ScalatestCommandWorld.within { world =>
          val selectingCoreIt = givenTheBackground(world)
          val consolidatedTest = setsATestArgumentThatSelectsTheSlowTests(And, selectingCoreIt)

          val run = whenPriyaRunsTheConsolidatedTestModuleSuccessfully(world, consolidatedTest)

          theConsolidatedOutputShouldShow(Then, run, "the test `writes the ledger`", "- writes the ledger")
          theConsolidatedOutputShouldNotShow(But, run, "the test `reads the ledger`", "- reads the ledger")

          And(s"the test worker of `$coreIt` should receive the test argument")
          world.build.testArgumentsOfWorkers(coreIt) shouldBe Seq(Seq("-n", slow))
        }
      }

      Scenario("A suite matcher set by a `ConsolidatedTest` module selects the test classes that run") {
        ScalatestCommandWorld.within { world =>
          val selectingCoreIt = givenTheBackground(world)
          val consolidatedTest = sets(And, selectingCoreIt, "a suite matcher that selects the suite `samples.LedgerWriteIt`")(_.s("samples.LedgerWriteIt"))

          val run = whenPriyaRunsTheConsolidatedTestModuleSuccessfully(world, consolidatedTest)

          theConsolidatedOutputShouldShow(Then, run, "the suite `samples.LedgerWriteIt`", "LedgerWriteIt:")
          theConsolidatedOutputShouldNotShow(But, run, "the suite `samples.LedgerReadIt`", "LedgerReadIt:")
        }
      }

      Scenario("A suite matcher set by a `ConsolidatedTest` module that matches no test class fails the module") {
        ScalatestCommandWorld.within { world =>
          val selectingCoreIt = givenTheBackground(world)
          val consolidatedTest = sets(And, selectingCoreIt, "a suite matcher that selects the suite `samples.Gone`")(_.s("samples.Gone"))

          val run = whenPriyaRunsTheConsolidatedTestModule(world, consolidatedTest)

          Then(s"`${integrationTests.value}` should fail, naming the suite matcher")
          failureMessageOf(run) shouldBe "scalatest/test: no tests matched -s samples.Gone in any selected module"
        }
      }
    }

    Rule("A `ConsolidatedTest` module's output arguments choose the outputs of `scalatest/test`") {

      Scenario("An output argument set by a `ConsolidatedTest` module writes the output it names") {
        ScalatestCommandWorld.within { world =>
          theBuildHasTheTestModuleCoreIt(Given, world)
          val selectingCoreIt = theConsolidatedTestModuleSetsTheModuleSelector(And)
          val consolidatedTest = setsAnOutputArgumentThatWritesJsonOutput(And, selectingCoreIt)

          whenPriyaRunsTheConsolidatedTestModuleSuccessfully(world, consolidatedTest)

          Then(s"`$jsonReport` should hold the JSON output of the tests of `$coreIt`")
          world.files.jsonRoot(jsonReport).moduleNodeNames shouldBe Seq(coreIt)
        }
      }

      Scenario("A `ConsolidatedTest` module can choose a terse file") {
        ScalatestCommandWorld.within { world =>
          Given("the `ConsolidatedTest` module `fast` sets terse progress in `terse.txt`")
          val fast = NamedArgumentValue(ArgumentValueName("fast"), Consolidation.select(coreIt).f(Consolidation.P.t, "terse.txt"))

          And("`fast` runs 2 tests, which succeed")
          val suite = SampleSuite("LedgerIt", Seq(SampleTest("opens the ledger"), SampleTest("closes the ledger")))
          world.build.addTestModule(coreIt, ScenarioTestModule(suites = Seq(suite)))

          When("Priya runs `fast`")
          runConsolidatedTestModule(world, fast.name)(fast.arguments)

          Then("`terse.txt` should hold only `..`")
          HumanReadableLines.withoutColour(world.files.text("terse.txt")) shouldBe ".."
        }
      }
    }

    Rule("A `ConsolidatedTest` module can start from an argument value that the build defines elsewhere") {

      Scenario("A `ConsolidatedTest` module leaves the argument value it starts from unchanged") {
        ScalatestCommandWorld.within { world =>
          theTestModuleHoldsTheLedgerTests(Given, world)
          And(s"the argument value `${shared.value}` sets the module selector `$coreIt`")
          val sharedValue = NamedArgumentValue(shared, Consolidation.select(coreIt))
          setsATestArgumentThatSelectsTheSlowTests(And, startsFromShared(And, integrationTests, sharedValue))
          val smokeTests = startsFromShared(And, ArgumentValueName("smokeTests"), sharedValue)

          val run = whenPriyaRunsTheConsolidatedTestModuleSuccessfully(world, smokeTests)

          theConsolidatedOutputShouldShow(Then, run, "the test `reads the ledger`", "- reads the ledger")
        }
      }
    }

    Rule("A `ConsolidatedTest` module can halt on failure") {

      /** @param argumentValue runs the scenario's own `Given` steps, and returns the arguments that `integrationTests` has */
      def givenTheBackground(build: InMemoryBuild)(argumentValue: => NamedArgumentValue): Unit = {
        Given(s"Priya is running the `ConsolidatedTest` module `${integrationTests.value}`")
        And("the tests of the selected module `web.it` have not started")

        val (consolidationArguments, testArguments) = argumentValue.arguments.argumentsResolvedWith(os.pwd / "out" / integrationTests.value)
        build.startScalatestTest(consolidationArguments, testArguments)
        build.runChecks()
        build.selectedModule(inMemoryWebIt.name).testClassesStarted shouldBe empty
      }

      Scenario("A `ConsolidatedTest` module that halts on failure stops another module's tests from starting") {
        InMemoryBuild.within(inMemoryCoreIt, inMemoryWebIt) { build =>
          givenTheBackground(build) {
            haltsOnFailure(And, selectsCoreItAndWebIt(Given, integrationTests))
          }

          whenATestFails(build, inMemoryCoreIt)

          theTestsShouldNotStart(Then, build, inMemoryWebIt)
        }
      }

      Seq[(String, Arguments => Arguments)]("nothing" -> identity, "halting on failure" -> (_.haltOnFailure)).foreach { (addition, add) =>
        Scenario(s"A `ConsolidatedTest` module halts on failure if the argument value that it starts from does: adding $addition") {
          InMemoryBuild.within(inMemoryCoreIt, inMemoryWebIt) { build =>
            givenTheBackground(build) {
              Given("the argument value `shared` selects `core.it` and `web.it`")
              val sharedValue = haltsOnFailure(And, NamedArgumentValue(shared, Consolidation.select("core.it", "web.it")))
              And(s"`${integrationTests.value}` starts from `shared`, adding $addition")
              NamedArgumentValue(integrationTests, add(sharedValue.arguments))
            }

            whenATestFails(build, inMemoryCoreIt)

            theTestsShouldNotStart(Then, build, inMemoryWebIt)
          }
        }
      }

      Scenario("A `ConsolidatedTest` module that halts on failure fails if a test fails") {
        InMemoryBuild.within(inMemoryCoreIt, inMemoryWebIt) { build =>
          givenTheBackground(build) {
            haltsOnFailure(And, selectsCoreItAndWebIt(Given, integrationTests))
          }

          whenATestFails(build, inMemoryCoreIt)

          Then(s"`${integrationTests.value}` should fail")
          build.finish().result.isLeft shouldBe true
        }
      }
    }

    Rule("A `ConsolidatedTest` module with an invalid definition or argument fails to compile, or fails before any test runs") {

      nonCompilingConsolidatedTests.foreach { example =>
        Scenario(s"A build defining a `ConsolidatedTest` module with an invalid definition or argument fails to compile: ${example.description}") {
          Given(s"the build defines ${example.description}")

          val errors = whenPriyaCompilesTheBuild(example.compile())

          Then("the build should fail to compile")
          errors should not be empty
        }
      }

      Scenario("A `ConsolidatedTest` module that sets terse progress on the console fails to compile") {
        Given("the `ConsolidatedTest` module `fast` sets terse progress on the console")
        val terseProgress = Consolidation.P.t

        val errors = whenPriyaCompilesTheBuild(typeCheckErrors("""Consolidation.select("core.it").o(terseProgress)"""))

        Then("the build should fail to compile")
        errors should not be empty
      }

      Scenario("A `ConsolidatedTest` module that sets a thread count below 1 fails before any test runs") {
        ScalatestCommandWorld.within { world =>
          world.addJvmTestModules(Seq(coreIt))
          Given(s"the `ConsolidatedTest` module `${integrationTests.value}` sets a thread count of 0")
          val consolidatedTest = NamedArgumentValue(integrationTests, Consolidation.select(coreIt).P(0))

          val run = whenPriyaRunsTheConsolidatedTestModule(world, consolidatedTest)

          Then(s"`${integrationTests.value}` should fail")
          failureMessageOf(run) should include("thread count")
          noTestsShouldRun(But, world)
        }
      }

      Scenario("A `ConsolidatedTest` module that sets a second `-o` output argument fails before any test runs") {
        ScalatestCommandWorld.within { world =>
          world.addJvmTestModules(Seq(coreIt))
          Given(s"the `ConsolidatedTest` module `${integrationTests.value}` sets an output argument that shows human-readable output")
          And(s"`${integrationTests.value}` sets an output argument that shows no consolidated output")

          val run = whenPriyaRunsTheConsolidatedTestModule(world, integrationTests)(Consolidation.select(coreIt).o(Consolidation.H).o())

          Then(s"`${integrationTests.value}` should fail")
          failureMessageOf(run) shouldBe "scalatest/test: takes at most one -o"
          noTestsShouldRun(But, world)
        }
      }
    }
  }

  private def theTestModuleHoldsTheLedgerTests(keyword: String => Unit, world: ScalatestCommandWorld): Unit = {
    keyword(
      s"""the test module `$coreIt` holds these tests:
         |  | suite                   | test              | tag            |
         |  | `samples.LedgerWriteIt` | writes the ledger | `$slow` |
         |  | `samples.LedgerReadIt`  | reads the ledger  |                |""".stripMargin
    )
    val ledgerSuites = Seq(
      SampleSuite("LedgerWriteIt", Seq(SampleTest("writes the ledger", tags = Set(slow)))),
      SampleSuite("LedgerReadIt", Seq(SampleTest("reads the ledger")))
    )
    world.build.addTestModule(coreIt, ScenarioTestModule(suites = ledgerSuites))
  }

  private def theBuildHasTheTestModuleCoreIt(keyword: String => Unit, world: ScalatestCommandWorld): Unit = {
    keyword(s"the build has the test module `$coreIt`")
    world.addJvmTestModules(Seq(coreIt))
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

  private def selectsCoreItAndWebIt(keyword: String => Unit, name: ArgumentValueName): NamedArgumentValue = {
    keyword(s"`${name.value}` selects `core.it` and `web.it`")
    NamedArgumentValue(name, Consolidation.select("core.it", "web.it"))
  }

  private def haltsOnFailure(keyword: String => Unit, argumentValue: NamedArgumentValue): NamedArgumentValue = {
    keyword(s"`${argumentValue.name.value}` halts on failure")
    argumentValue.changed(_.haltOnFailure)
  }

  private def setsAnOutputArgumentThatWritesJsonOutput(keyword: String => Unit, argumentValue: NamedArgumentValue): NamedArgumentValue =
    sets(keyword, argumentValue, s"an output argument that writes JSON output to `$jsonReport`")(_.f(Consolidation.J, jsonReport))

  private def setsATestArgumentThatSelectsTheSlowTests(keyword: String => Unit, consolidatedTest: NamedArgumentValue): NamedArgumentValue =
    sets(keyword, consolidatedTest, s"a test argument that selects the tests tagged `$slow`")(_.n(slow))

  private def whenPriyaRunsTheConsolidatedTestModuleSuccessfully(world: ScalatestCommandWorld, consolidatedTest: NamedArgumentValue): CommandRun = {
    val run = whenPriyaRunsTheConsolidatedTestModule(world, consolidatedTest)
    run.result shouldBe Right(())
    run
  }

  private def whenPriyaRunsTheConsolidatedTestModule(world: ScalatestCommandWorld, consolidatedTest: NamedArgumentValue): CommandRun =
    whenPriyaRunsTheConsolidatedTestModule(world, consolidatedTest.name)(consolidatedTest.arguments)

  private def whenPriyaRunsTheConsolidatedTestModule(world: ScalatestCommandWorld, name: ArgumentValueName)(arguments: => Arguments): CommandRun = {
    When(s"Priya runs the `ConsolidatedTest` module `${name.value}`")
    runConsolidatedTestModule(world, name)(arguments)
  }

  private def runConsolidatedTestModule(world: ScalatestCommandWorld, name: ArgumentValueName)(arguments: => Arguments): CommandRun = {
    world.build.addConsolidatedTest(name.value, arguments)
    world.build.run(Seq(name.value))
  }

  private def whenPriyaCompilesTheBuild(typeCheck: => List[Error]): List[Error] = {
    When("Priya compiles the build")
    typeCheck
  }

  private def noTestsShouldRun(keyword: String => Unit, world: ScalatestCommandWorld): Unit = {
    keyword("no tests should run")
    world.build.testArgumentsOfWorkers(coreIt) shouldBe empty
    world.build.testsRun shouldBe empty
  }

  /** @param line the line of the human-readable output, without colour or indent, that shows it */
  private def theConsolidatedOutputShouldShow(keyword: String => Unit, run: CommandRun, shown: String, line: String): Unit = {
    keyword(s"the consolidated output should show $shown")
    run.stdoutWithoutColourOrIndent should contain(line)
  }

  /** @param line the line of the human-readable output, without colour or indent, that would show it */
  private def theConsolidatedOutputShouldNotShow(keyword: String => Unit, run: CommandRun, notShown: String, line: String): Unit = {
    keyword(s"the consolidated output should not show $notShown")
    run.stdoutWithoutColourOrIndent should not contain line
  }
}
