package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HaltOnFailureSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  private val coreTest: InMemoryTestModule = moduleWithOneTest("core.test", "core.LedgerSpec")

  private val webTest: InMemoryTestModule = moduleWithOneTest("web.test", "web.PageSpec")

  private def moduleWithOneTest(module: String, testClass: String): InMemoryTestModule =
    InMemoryTestModule(ModuleName(module), forkGroups = Seq(Seq(InMemoryTestClass(TestClassName(testClass), tests = Seq("the only test")))))

  Feature("Halting on failure") {

    Rule("The user chooses whether `scalatest/test` halts on failure") {

      Scenario("Not halting on failure, `scalatest/test` starts another module's tests after a failure") {
        InMemoryBuild.within(coreTest, webTest) { build =>
          Given("Priya is running `scalatest/test` on `core.test` and `web.test` without halting on failure")
          build.startScalatestTest("core.test", "web.test")
          build.runChecks()

          theTestsHaveNotStarted(And, build, "web.test")

          whenATestFails(build, "core.test")

          Then("the tests of `web.test` should start")
          build.finish()
          build.selectedModule("web.test").testClassesStarted should not be empty
        }
      }
    }
  }

  /** The build holds the tests of each module until a step runs them. */
  private def theTestsHaveNotStarted(keyword: String => Unit, build: InMemoryBuild, module: String): Unit = {
    keyword(s"the tests of `$module` have not started")
    build.selectedModule(module).testClassesStarted shouldBe empty
  }

  private def whenATestFails(build: InMemoryBuild, module: String): Unit = {
    When(s"a test of `$module` fails")
    val selected = build.selectedModule(module)
    build.run(selected.testRun)
    val worker = selected.testWorkers.head
    worker.start()
    worker.startNextTestClass()
    worker.fail(worker.startNextTest())
  }
}
