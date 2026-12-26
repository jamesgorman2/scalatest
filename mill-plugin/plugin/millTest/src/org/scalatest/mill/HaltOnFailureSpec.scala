package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HaltOnFailureSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  /**
   * What happens to `core.test` before the tests of `web.test` start.
   *
   * @param coreTest      `core.test`, as the example needs it
   * @param testArguments the `--` that the user types after the module selectors, and what follows it
   */
  private final case class Example(description: String, coreTest: InMemoryTestModule = coreTest, testArguments: Seq[String] = Nil)(
      val happenIn: InMemoryBuild => Unit
  )

  private val coreTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("core.test"), TestClassName("core.LedgerSpec"))

  private val apiTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("api.test"), TestClassName("api.OrdersSpec"))

  private val webTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("web.test"), TestClassName("web.PageSpec"))

  private val failures: Seq[Example] = Seq(
    Example("the check of `core.test` fails") { build =>
      build.fail(build.selectedModule(coreTest.name).check, "Resolution failed")
    },
    Example("`core.test` fails to compile") { build =>
      build.runChecks()
      build.fail(build.selectedModule(coreTest.name).compile, "Compilation failed")
    },
    Example("a test of `core.test` fails while another of its tests is running") { build =>
      build.runChecks()
      val worker = build.startFirstTestClass(coreTest.name)
      val test = worker.startNextTest()
      worker.startNextTest()
      worker.fail(test)
    },
    Example("a test worker of `core.test` dies") { build =>
      build.runChecks()
      build.startFirstTestClass(coreTest.name).die()
    }
  )

  private val outcomesThatAreNotFailures: Seq[Example] = Seq(
    Example("a run of `core.test` reports a test as pending") { build =>
      build.runChecks()
      val worker = build.startFirstTestClass(coreTest.name)
      worker.pend(worker.startNextTest())
    },
    Example(
      "`core.test` ends with the outcome no tests matched",
      coreTest = coreTest.copy(forkGroups = Nil),
      testArguments = Seq("--", "-n", "samples.Slow")
    ) { build =>
      build.runChecks()
      build.run(build.selectedModule(coreTest.name).testRun)
    }
  )

  Feature("Halting on failure") {

    Rule("`scalatest/test` halts once it learns of a failure") {

      def givenTheBackground(build: InMemoryBuild, testArguments: Seq[String]): Unit = {
        Given("Priya is running `scalatest/test` on `core.test` and `web.test`, halting on failure")
        build.startScalatestTestHaltingOnFailure(Seq("core.test", "web.test") ++ testArguments*)

        theTestsHaveNotStarted(And, build, webTest)
      }

      failures.foreach { failure =>
        Scenario(s"A failure of any kind keeps another module's tests from starting: ${ failure.description }") {
          InMemoryBuild.within(failure.coreTest, webTest) { build =>
            givenTheBackground(build, failure.testArguments)

            When(failure.description)
            failure.happenIn(build)

            Then("the tests of `web.test` should not start")
            build.finish()
            build.selectedModule(webTest.name).testClassesStarted shouldBe empty
          }
        }
      }

      outcomesThatAreNotFailures.foreach { outcome =>
        Scenario(s"An outcome that is not a failure lets another module's tests start: ${ outcome.description }") {
          InMemoryBuild.within(outcome.coreTest, webTest) { build =>
            givenTheBackground(build, outcome.testArguments)

            When(outcome.description)
            outcome.happenIn(build)

            theTestsShouldStart(Then, build, webTest)
          }
        }
      }
    }

    Rule("What `scalatest/test` reports once it has halted") {

      Scenario("A module that has not started when `scalatest/test` halts is shown as not run") {
        InMemoryBuild.within(coreTest, apiTest, webTest) { build =>
          Given("Priya is running `scalatest/test` on `core.test`, `api.test` and `web.test`, halting on failure")
          build.startScalatestTestHaltingOnFailure("core.test", "api.test", "web.test", "-fJ", "report.json")
          build.runChecks()

          theTestsHaveNotStarted(Given, build, webTest)

          whenATestFails(build, coreTest)

          Then("the consolidated output should show `web.test` as not run, with the reason halt on failure")
          build.finish()
          val webTestNode = JsonOutputRoot.read(build.textOf(os.sub / "report.json")).moduleNode(webTest.name)
          (webTestNode.outcome, webTestNode.reason) shouldBe ((Some("notRun"), Some("haltOnFailure")))

          But("the consolidated output should not show `web.test` as failed")
          webTestNode.failed shouldBe false
        }
      }
    }

    Rule("The user chooses whether `scalatest/test` halts on failure") {

      Scenario("Not halting on failure, `scalatest/test` starts another module's tests after a failure") {
        InMemoryBuild.within(coreTest, webTest) { build =>
          Given("Priya is running `scalatest/test` on `core.test` and `web.test` without halting on failure")
          build.startScalatestTest("core.test", "web.test")
          build.runChecks()

          theTestsHaveNotStarted(And, build, webTest)

          whenATestFails(build, coreTest)

          theTestsShouldStart(Then, build, webTest)
        }
      }
    }
  }

  /** The build holds the tests of each module until a step runs them. */
  private def theTestsHaveNotStarted(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    keyword(s"the tests of `${ module.name.value }` have not started")
    build.selectedModule(module.name).testClassesStarted shouldBe empty
  }

  private def whenATestFails(build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    When(s"a test of `${ module.name.value }` fails")
    val worker = build.startFirstTestClass(module.name)
    worker.fail(worker.startNextTest())
  }

  private def theTestsShouldStart(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    keyword(s"the tests of `${ module.name.value }` should start")
    build.finish()
    build.selectedModule(module.name).testClassesStarted should not be empty
  }
}
