package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class HaltOnFailureJourneySpec extends AnyFreeSpec with JourneyKeywords with should.Matchers {

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private val orders: TestClassName = TestClassName("api.OrdersSpec")

  private val refunds: TestClassName = TestClassName("api.RefundsSpec")

  private val coreTest: InMemoryTestModule =
    moduleOf("core.test", ledger -> Seq("opens the ledger", "closes the ledger"), statement -> Seq("prints a statement"))

  private val apiTest: InMemoryTestModule = moduleOf("api.test", orders -> Seq("places an order"), refunds -> Seq("refunds an order"))

  private val webTest: InMemoryTestModule = moduleOf("web.test", TestClassName("web.PageSpec") -> Seq("shows a page"))

  private val report: os.SubPath = os.sub / "report.json"

  private def moduleOf(name: String, testClasses: (TestClassName, Seq[String])*): InMemoryTestModule =
    InMemoryTestModule(ModuleName(name), forkGroups = Seq(testClasses.map((testClass, tests) => InMemoryTestClass(testClass, tests.map(TestName(_))))))

  private def priyaRunsScalatestTest(build: InMemoryBuild): Unit = {
    Step("Priya runs `scalatest/test` on all three modules, halting on failure")
    build.startScalatestTest("core.test", "api.test", "web.test", "--halt-on-failure", "-fJ", report.toString)
    build.runChecks()
  }

  private def webTestHasNotStarted(build: InMemoryBuild): Unit = {
    Step("`web.test` has not started")
    build.selectedModule(webTest.name).testWorkers shouldBe empty
  }

  private def theTestsOfWebTestShouldNotStart(build: InMemoryBuild): Unit = {
    Step("The tests of `web.test` should not start")
    build.selectedModule(webTest.name).testClassesStarted shouldBe empty
  }

  private def webTestShouldBeShownAsNotRun(output: JsonOutputRoot): Unit = {
    Step("The consolidated output should show `web.test` as not run")
    output.moduleNode(webTest.name).outcome shouldBe Some("notRun")
  }

  "A failed test halts the rest of `scalatest/test`" in {
    Goal("Priya, a developer, learns of a failure without waiting for the tests that have not started.")

    Step("Priya's build has the test modules `core.test`, `api.test` and `web.test`")
    InMemoryBuild.within(coreTest, apiTest, webTest) { build =>
      priyaRunsScalatestTest(build)

      Step("`core.test` and `api.test` are each running one test class")
      val coreWorker = build.startFirstTestClass(coreTest.name)
      val apiWorker = build.startFirstTestClass(apiTest.name)
      (coreWorker.testClassRunning, apiWorker.testClassRunning) shouldBe ((Some(ledger), Some(orders)))

      Step("`core.test` and `api.test` each have another test class waiting")
      (coreWorker.testClassesTaken, apiWorker.testClassesTaken) shouldBe ((Set(ledger), Set(orders)))

      webTestHasNotStarted(build)

      Step("A test in the running test class of `core.test` fails")
      coreWorker.fail(coreWorker.startNextTest())

      Step("The running test class of `core.test` should start no further tests")
      val run = build.finish()
      val output = build.jsonRoot(report)
      output.testNode("closes the ledger").holds("startedAt") shouldBe false

      Step("The running test class of `api.test` should finish")
      output.moduleNode(apiTest.name).suiteNode(orders).hasCompleted shouldBe true

      Step("The waiting test classes should not start")
      (coreWorker.testClassesStarted, apiWorker.testClassesStarted) shouldBe ((Seq(ledger), Seq(orders)))

      theTestsOfWebTestShouldNotStart(build)

      Step("The consolidated output should show the results of the test classes that ran")
      Seq("opens the ledger", "places an order").map(output.testNode(_).outcome) shouldBe Seq(Some("failed"), Some("succeeded"))

      Step("The consolidated output should show the tests that the failed test class did not start as not run")
      output.testNode("closes the ledger").outcome shouldBe Some("notRun")

      Step("The consolidated output should show each waiting test class as not run")
      output.moduleNode(coreTest.name).suiteNode(statement).outcome shouldBe Some("notRun")
      output.moduleNode(apiTest.name).suiteNode(refunds).outcome shouldBe Some("notRun")

      webTestShouldBeShownAsNotRun(output)

      Step("`scalatest/test` should fail, naming only `core.test`")
      run.testModulesNamedInFailure shouldBe Seq("core.test")
    }
  }

  "A module that does not compile halts the rest of `scalatest/test`" in {
    Goal("Priya, a developer, learns that a module does not compile without waiting for the tests that have not started.")

    Step("Priya's build has the test modules `core.test`, `api.test` and `web.test`")
    InMemoryBuild.within(coreTest, apiTest, webTest) { build =>
      priyaRunsScalatestTest(build)

      Step("`core.test` is running one test class")
      val coreWorker = build.startFirstTestClass(coreTest.name)
      coreWorker.testClassRunning shouldBe Some(ledger)

      Step("`core.test` has another test class waiting")
      coreWorker.testClassesTaken shouldBe Set(ledger)

      webTestHasNotStarted(build)

      Step("`api.test` fails to compile")
      build.fail(build.selectedModule(apiTest.name).compile, "Compilation failed")

      Step("The running test class of `core.test` should finish")
      val run = build.finish()
      val output = build.jsonRoot(report)
      output.moduleNode(coreTest.name).suiteNode(ledger).hasCompleted shouldBe true

      Step("The waiting test class of `core.test` should not start")
      coreWorker.testClassesStarted shouldBe Seq(ledger)

      theTestsOfWebTestShouldNotStart(build)

      Step("The consolidated output should show the results of the test class that ran")
      Seq("opens the ledger", "closes the ledger").map(output.testNode(_).outcome) shouldBe Seq(Some("succeeded"), Some("succeeded"))

      Step("The consolidated output should show the compile failure of `api.test`")
      exactly(1, output.moduleNode(apiTest.name).failureMessages) should include("Compilation failed")

      Step("The consolidated output should show the waiting test class of `core.test` as not run")
      output.moduleNode(coreTest.name).suiteNode(statement).outcome shouldBe Some("notRun")

      webTestShouldBeShownAsNotRun(output)

      Step("`scalatest/test` should fail, naming only `api.test`")
      run.testModulesNamedInFailure shouldBe Seq("api.test")
    }
  }
}
