package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.InMemoryJvmTestModule.Launch
import org.scalatest.mill.workers.WorkerExit

final class ModulesThatGiveNoTestResultSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private val coreSuite: SampleSuite = SampleSuite("CoreSuite", Seq(SampleTest("pops")))

  private val apiSuite: SampleSuite = SampleSuite("ApiSuite", Seq(SampleTest("pushes", tags = Set("samples.Slow"))))

  private final case class CoreTest(description: String, module: ScenarioTestModule)

  private val withNoTestClass: CoreTest = CoreTest("has no test class", ScenarioTestModule())

  private def withItsOwnArguments(arguments: String*): CoreTest =
    CoreTest(
      s"has the suite `samples.CoreSuite` and its `testArgsDefault` is `${arguments.mkString(" ")}`, which matches none of its tests",
      ScenarioTestModule(suites = Seq(coreSuite), testArgsDefault = arguments)
    )

  private def givenApiTest(world: ScalatestCommandWorld): Unit = {
    Given("`api.test` has the suite `samples.ApiSuite`, whose one test `pushes` succeeds and is tagged `samples.Slow`")
    world.build.addTestModule("api.test", ScenarioTestModule(suites = Seq(apiSuite)))
  }

  private def andCoreTest(world: ScalatestCommandWorld, coreTest: CoreTest): Unit = {
    And(s"`core.test` ${coreTest.description}")
    world.build.addTestModule("core.test", coreTest.module)
  }

  private def whenInvokedOnBothModulesWith(world: ScalatestCommandWorld, testArguments: String*): CommandRun =
    whenInvokedWithTheArguments(world, report, Seq("api.test", "core.test"))("--" +: testArguments*)

  Feature("Modules that give no test result") {

    Rule("A module that gives no test result fails where the command's own arguments do not filter which tests run") {
      for (
        (coreTest, failure) <- Seq(
          withNoTestClass -> "no tests returned",
          withItsOwnArguments("-w", "samples.Gone") -> "testArgsDefault -w samples.Gone returned no tests",
          withItsOwnArguments("-n", "samples.Gone") -> "testArgsDefault -n samples.Gone returned no tests"
        )
      ) {
        Scenario(s"`core.test` ${coreTest.description}, and the command has no argument that filters which tests run") {
          ScalatestCommandWorld.within { world =>
            givenApiTest(world)
            andCoreTest(world, coreTest)

            val run = whenInvokedOnBothModulesWith(world, "-P2")

            Then(s"`core.test` should have one failure, `$failure`")
            world.files.jsonRoot(report).moduleNode(ModuleName("core.test")).failureMessages shouldBe Seq(failure)

            And("scalatest/test should fail with the message `The tests of core.test failed`")
            failureMessageOf(run) shouldBe "scalatest/test: The tests of core.test failed"
          }
        }
      }
    }

    Rule("A module that gives no test result does not fail where the command's own arguments filter which tests run") {
      for {
        coreTest <- Seq(withNoTestClass, withItsOwnArguments("-w", "samples.Gone"))
        testArguments <- Seq(Seq("-s", "samples.ApiSuite"), Seq("-n", "samples.Slow"), Seq("-z", "pushes"))
      }
        noTestsMatchedInCoreTest(coreTest, testArguments)

      noTestsMatchedInCoreTest(CoreTest("has the suite `samples.CoreSuite`", ScenarioTestModule(suites = Seq(coreSuite))), Seq("-z", "pushes"))
    }

    Rule("A module that has already failed does not also fail for giving no test result") {
      Scenario("A test worker dies during a test") {
        Given("`core.test` has the suite `samples.StackSpec`")
        val coreTest = InMemoryJvmTestModule.withWorkerPerForkGroup(Launch.writing(runThatEndsDuringATest, WorkerExit.WithoutResult))

        When("its test worker dies during the suite's test `pushes`")
        coreTest.run()

        Then("the worker's run should be aborted")
        coreTest.state.runs.map(_.outcome) should matchPattern { case Seq(Some(NodeResultState.Aborted(_))) => }

        And("`core.test` should have no failure attached")
        coreTest.failures shouldBe empty
      }
    }
  }

  private def noTestsMatchedInCoreTest(coreTest: CoreTest, testArguments: Seq[String]): Unit =
    Scenario(s"`core.test` ${coreTest.description}, and the command has `${testArguments.mkString(" ")}`") {
      ScalatestCommandWorld.within { world =>
        givenApiTest(world)
        andCoreTest(world, coreTest)

        val run = whenInvokedOnBothModulesWith(world, testArguments*)

        Then("`core.test` should have the outcome noTestsMatched, and no failure attached")
        val module = world.files.jsonRoot(report).moduleNode(ModuleName("core.test"))
        module.outcome shouldBe Some("noTestsMatched")
        module.failureMessages shouldBe empty

        scalatestTestSucceeds(And, run)
      }
    }

  private val runThatEndsDuringATest: String = {
    val suite = new SuiteEventLog("samples.StackSpec", Seq("pushes"))
    Seq(
      EventLogs.runStarted,
      suite.structure,
      EventLogs.runStarting(testCount = 1)(1),
      suite.suiteStarting(2),
      suite.testStarting("pushes")(3)
    ).map(_ + "\n").mkString
  }
}
