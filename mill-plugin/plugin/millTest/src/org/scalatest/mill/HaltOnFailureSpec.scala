package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HaltOnFailureSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  /**
   * What happens to `core.test` before the tests of `web.test` start.
   *
   * @param coreTest      `core.test`, as the example needs it
   * @param testArguments what the user types after `--`
   */
  private final case class Example(description: String, coreTest: InMemoryTestModule = coreTest, testArguments: Seq[String] = Nil)(
      val happenIn: InMemoryBuild => Unit
  )

  private val coreTest: InMemoryTestModule = moduleWithOneTestClass("core.test", "core.LedgerSpec")

  private val apiTest: InMemoryTestModule = moduleWithOneTestClass("api.test", "api.OrdersSpec")

  private val webTest: InMemoryTestModule = moduleWithOneTestClass("web.test", "web.PageSpec")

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
      val worker = workerRunningATestClass(build, coreTest)
      val test = worker.startNextTest()
      worker.startNextTest()
      worker.fail(test)
    },
    Example("a test worker of `core.test` dies") { build =>
      build.runChecks()
      workerRunningATestClass(build, coreTest).die()
    }
  )

  private val outcomesThatAreNotFailures: Seq[Example] = Seq(
    Example("a run of `core.test` reports a test as pending") { build =>
      build.runChecks()
      val worker = workerRunningATestClass(build, coreTest)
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

  private def moduleWithOneTestClass(module: String, testClass: String): InMemoryTestModule =
    InMemoryTestModule(
      ModuleName(module),
      forkGroups = Seq(Seq(InMemoryTestClass(TestClassName(testClass), tests = Seq("the first test", "the second test").map(TestName(_)))))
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
    val worker = workerRunningATestClass(build, module)
    worker.fail(worker.startNextTest())
  }

  private def theTestsShouldStart(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    keyword(s"the tests of `${ module.name.value }` should start")
    build.finish()
    build.selectedModule(module.name).testClassesStarted should not be empty
  }

  /** Start the module's tests, its first test worker, and that worker's first test class. */
  private def workerRunningATestClass(build: InMemoryBuild, module: InMemoryTestModule): InMemoryTestWorker = {
    val selected = build.selectedModule(module.name)
    build.run(selected.testRun)
    val worker = selected.testWorkers.head
    worker.start()
    worker.startNextTestClass()
    worker
  }
}
