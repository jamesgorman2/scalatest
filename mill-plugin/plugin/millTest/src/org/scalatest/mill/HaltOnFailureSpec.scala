package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HaltOnFailureSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  private val coreTest: InMemoryTestModule = moduleWithOneTest("core.test", "core.LedgerSpec")

  private val webTest: InMemoryTestModule = moduleWithOneTest("web.test", "web.PageSpec")

  private def moduleWithOneTest(module: String, testClass: String): InMemoryTestModule =
    InMemoryTestModule(ModuleName(module), forkGroups = Seq(Seq(InMemoryTestClass(TestClassName(testClass), tests = Seq(TestName("the only test"))))))

  Feature("Halting on failure") {

    Rule("The user chooses whether `scalatest/test` halts on failure") {

      Scenario("Not halting on failure, `scalatest/test` starts another module's tests after a failure") {
        InMemoryBuild.within(coreTest, webTest) { build =>
          Given("Priya is running `scalatest/test` on `core.test` and `web.test` without halting on failure")
          build.startScalatestTest("core.test", "web.test")
          build.runChecks()

          theTestsHaveNotStarted(And, build, webTest)

          whenATestFails(build, coreTest)

          Then("the tests of `web.test` should start")
          build.finish()
          build.selectedModule(webTest.name).testClassesStarted should not be empty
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
    val selected = build.selectedModule(module.name)
    build.run(selected.testRun)
    val worker = selected.testWorkers.head
    worker.start()
    worker.startNextTestClass()
    worker.fail(worker.startNextTest())
  }
}
