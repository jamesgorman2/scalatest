package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.modules.dependencies.LibraryVersion
import org.scalatest.mill.modules.dependencies.ResolvedDependency

final class HaltOnFailureSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with InMemoryBuildSteps {

  /**
   * What happens to `core.test` while the tests of `web.test` have not started.
   *
   * @param coreTest      `core.test`, as the example needs it
   * @param testArguments the `--` that the user types after the module selectors, and what follows it
   */
  private final case class Example(description: String, coreTest: InMemoryTestModule = coreTest, testArguments: Seq[String] = Nil)(
      val happenIn: InMemoryBuild => Unit
  )

  private val ledger: TestClassName = TestClassName("core.LedgerSpec")

  private val invoice: TestClassName = TestClassName("core.InvoiceSpec")

  private val statement: TestClassName = TestClassName("core.StatementSpec")

  private val orders: TestClassName = TestClassName("api.OrdersSpec")

  private val refunds: TestClassName = TestClassName("api.RefundsSpec")

  private val coreTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("core.test"), ledger)

  private val apiTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("api.test"), orders)

  private val webTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("web.test"), TestClassName("web.PageSpec"))

  private val toolTest: InMemoryTestModule = InMemoryTestModule.withOneTestClass(ModuleName("tool.test"), TestClassName("tool.CompilerSpec"))

  private val toolTestOfAnotherRelease: InMemoryTestModule =
    toolTest.copy(scalaTestDependency = ResolvedDependency.pluginScalaTestVersion.copy(version = LibraryVersion("3.2.19")))

  private val ledgerClass: InMemoryTestClass = InMemoryTestClass(ledger, Seq("opens the ledger", "closes the ledger").map(TestName(_)))

  private val ledgerAudit: NestedSuite = NestedSuite("core.LedgerAuditSpec", Seq("audits the ledger"))

  private val report: os.SubPath = os.sub / "report.json"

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
        build.startScalatestTest(Seq("core.test", "web.test", "--halt-on-failure") ++ testArguments*)

        theTestsHaveNotStarted(And, build, webTest)
      }

      failures.foreach { failure =>
        Scenario(s"A failure of any kind keeps another module's tests from starting: ${ failure.description }") {
          InMemoryBuild.within(failure.coreTest, webTest) { build =>
            givenTheBackground(build, failure.testArguments)

            When(failure.description)
            failure.happenIn(build)

            theTestsShouldNotStart(Then, build, webTest)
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

    Rule("Once `scalatest/test` has halted, what is waiting does not start and what has not failed finishes") {

      def givenTheBackground(build: InMemoryBuild): Unit = {
        Given("Priya is running `scalatest/test` on `core.test` and `api.test`, halting on failure")
        build.startScalatestTest("core.test", "api.test", "--halt-on-failure", "-fJ", report.toString)
        build.runChecks()
      }

      Seq((coreTest, invoice), (apiTest, orders)).foreach { (module, testClass) =>
        Scenario(s"A running test class that has not failed finishes: `${ testClass.value }`") {
          InMemoryBuild.within(coreTest.copy(forkGroups = Seq(testClasses(invoice, ledger)), jobs = 2), apiTest) { build =>
            givenTheBackground(build)

            Given("`core.test` is running the test classes `core.LedgerSpec` and `core.InvoiceSpec`")
            build.startTestClassInEachWorker(coreTest.name)
            testClassesRunningIn(build, coreTest) shouldBe Set(ledger, invoice)

            And("`api.test` is running the test class `api.OrdersSpec`")
            build.startTestClassInEachWorker(apiTest.name)
            testClassesRunningIn(build, apiTest) shouldBe Set(orders)

            whenATestOfTheLedgerFails(build)
            // End the ledger's worker first, so that `core.test` has only the invoice's worker to wait for. `finish` would end
            // the invoice's worker first.
            build.selectedModule(coreTest.name).workerRunning(ledger).runToEnd()

            theTestClassShouldFinish(build, module, testClass)
          }
        }
      }

      Scenario("A waiting test class of another running module does not start") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds)))) { build =>
          givenTheBackground(build)

          Given("`api.test` is running the test class `api.OrdersSpec`")
          build.startTestClassInEachWorker(apiTest.name)
          testClassesRunningIn(build, apiTest) shouldBe Set(orders)

          theTestClassIsWaiting(build, apiTest, refunds)

          whenATestFails(build, coreTest)

          theTestClassShouldNotStart(build, apiTest, refunds)
        }
      }

      Scenario("A waiting test class of the module that failed does not start") {
        InMemoryBuild.within(coreTest.copy(forkGroups = Seq(testClasses(invoice, ledger, statement)), jobs = 2), apiTest) { build =>
          givenTheBackground(build)

          Given("`core.test` is running the test classes `core.LedgerSpec` and `core.InvoiceSpec`, each in a test worker of its own")
          build.startTestClassInEachWorker(coreTest.name)
          testClassesRunningIn(build, coreTest) shouldBe Set(ledger, invoice)

          theTestClassIsWaiting(build, coreTest, statement)

          whenATestOfTheLedgerFails(build)

          theTestClassShouldNotStart(build, coreTest, statement)
        }
      }

      Scenario("A fork group without a running test worker does not start") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders), testClasses(refunds)))) { build =>
          givenTheBackground(build)

          Given("`api.test` has two fork groups")
          def workersOf(forkGroup: Int): Seq[InMemoryTestWorker] =
            build.selectedModule(apiTest.name).testWorkers.filter(_.worker.forkGroup == ForkGroup.at(forkGroup))

          And("only the first fork group has a running test worker")
          build.startFirstTestClass(apiTest.name)
          Seq(0, 1).map(workersOf(_).map(_.hasStarted)) shouldBe Seq(Seq(true), Seq(false))

          whenATestFails(build, coreTest)

          Then("no test worker of the second fork group should start")
          build.finish()
          workersOf(1).map(_.hasStarted) shouldBe Seq(false)
        }
      }

      Scenario("A running test worker that was given all its test classes at once runs them all") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds)), testBatchFrameworkTasks = true)) { build =>
          givenTheBackground(build)

          Given("`api.test` sets `testBatchFrameworkTasks`")

          And("the test worker of `api.test` was given the test classes `api.OrdersSpec` and `api.RefundsSpec`")
          build.startTestClassInEachWorker(apiTest.name)
          build.selectedModule(apiTest.name).testClassesTaken shouldBe Set(orders, refunds)

          And("the test worker is running `api.OrdersSpec`")
          testClassesRunningIn(build, apiTest) shouldBe Set(orders)

          whenATestFails(build, coreTest)

          theTestClassShouldFinish(build, apiTest, refunds)
        }
      }
    }

    Rule("What `scalatest/test` reports once it has halted") {

      def givenTheBackground(build: InMemoryBuild): Unit = {
        Given("Priya is running `scalatest/test` on `core.test`, `api.test` and `web.test`, halting on failure")
        build.startScalatestTest("core.test", "api.test", "web.test", "--halt-on-failure", "-oH", "-fJ", report.toString)
        build.runChecks()
      }

      Scenario("A module that has not started when `scalatest/test` halts is shown as not run") {
        InMemoryBuild.within(coreTest, apiTest, webTest) { build =>
          givenTheBackground(build)

          theTestsHaveNotStarted(Given, build, webTest)

          whenATestFails(build, coreTest)

          Then("the consolidated output should show `web.test` as not run, with the reason halt on failure")
          build.finish()
          val webTestNode = build.jsonRoot(report).moduleNode(webTest.name)
          (webTestNode.outcome, webTestNode.reason) shouldBe ((Some("notRun"), Some("haltOnFailure")))

          But("the consolidated output should not show `web.test` as failed")
          webTestNode.failed shouldBe false
        }
      }

      Scenario("A test class that is waiting when `scalatest/test` halts is shown under its module as not run") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds))), webTest) { build =>
          givenTheBackground(build)

          Given("`api.test` is running the test class `api.OrdersSpec`")
          build.startFirstTestClass(apiTest.name).testClassRunning shouldBe Some(orders)

          theTestClassIsWaiting(build, apiTest, refunds)

          whenATestFails(build, coreTest)

          Then("the consolidated output should show `api.RefundsSpec` under `api.test` as not run, with the reason halt on failure")
          build.finish()
          val refundsNode = build.jsonRoot(report).moduleNode(apiTest.name).suiteNode(refunds)
          (refundsNode.outcome, refundsNode.reason) shouldBe ((Some("notRun"), Some("haltOnFailure")))
        }
      }

      Seq("takes its test classes one at a time" -> false, "was given all its test classes at once" -> true).foreach { (howItGetsThem, isBatch) =>
        Scenario(s"A later test class of the test worker of a failed test class is shown once as not run: the test worker $howItGetsThem") {
          val coreTestOfTwoClasses = coreTest.copy(forkGroups = Seq(testClasses(ledger, statement)), testBatchFrameworkTasks = isBatch)
          InMemoryBuild.within(coreTestOfTwoClasses, apiTest, webTest) { build =>
            givenTheBackground(build)

            Given(s"the test worker that is running `core.LedgerSpec` $howItGetsThem")
            val worker = build.startFirstTestClass(coreTest.name)
            (worker.testClassRunning, worker.testClassesTaken.contains(statement)) shouldBe ((Some(ledger), isBatch))

            And("`core.StatementSpec` is the next test class of that test worker")

            When("a test of `core.LedgerSpec` fails")
            // The worker comes to its next test class before `scalatest/test` learns of the failure and drains any queue.
            worker.eventLog.heldBackDuring {
              worker.fail(worker.startNextTest())
              worker.finishTestClass()
              worker.startNextTestClass() shouldBe true
            }

            Then("the consolidated output should show `core.StatementSpec` once under `core.test` as not run, with the reason halt on failure")
            build.finish()
            build.jsonRoot(report).moduleNode(coreTest.name).suiteNodes(statement).map(node => (node.outcome, node.reason)) shouldBe
              Seq((Some("notRun"), Some("haltOnFailure")))
          }
        }
      }

      Scenario("The failure of `scalatest/test` leaves out the modules that did not fail") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds))), webTest) { build =>
          givenTheBackground(build)

          Given("the test class `api.RefundsSpec` of `api.test` is waiting")
          build.startFirstTestClass(apiTest.name).testClassesTaken should not contain refunds

          theTestsHaveNotStarted(And, build, webTest)

          whenATestFails(build, coreTest)

          Then("`scalatest/test` should fail, naming only `core.test`")
          build.finish().testModulesNamedInFailure shouldBe Seq("core.test")
        }
      }

      Scenario("A started module whose test classes are all waiting when `scalatest/test` halts is not shown as failed") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds))), webTest) { build =>
          givenTheBackground(build)

          Given("the tests of `api.test` have started")
          build.launchTestWorkers(apiTest.name) should not be empty

          And("every test class of `api.test` is waiting")
          build.selectedModule(apiTest.name).testClassesTaken shouldBe empty

          whenATestFails(build, coreTest)

          Then("the consolidated output should show every test class of `api.test` as not run")
          build.finish()
          val apiTestNode = build.jsonRoot(report).moduleNode(apiTest.name)
          Seq(orders, refunds).map(apiTestNode.suiteNode(_).outcome) shouldBe Seq(Some("notRun"), Some("notRun"))

          But("the consolidated output should not show `api.test` as failed")
          apiTestNode.failed shouldBe false
        }
      }

      Scenario("A test class that is not run counts only in the number of suites expected") {
        val waiting = Seq("api.PaymentsSpec", "api.RefundsSpec", "api.ReturnsSpec").map(TestClassName(_))
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders +: waiting*))), webTest) { build =>
          givenTheBackground(build)

          Given("`core.test` is running its only test class, `core.LedgerSpec`")
          build.startFirstTestClass(coreTest.name).testClassRunning shouldBe Some(ledger)

          And("`api.test` is running the test class `api.OrdersSpec`")
          build.startFirstTestClass(apiTest.name).testClassRunning shouldBe Some(orders)

          And("3 more test classes of `api.test` are waiting")
          build.selectedModule(apiTest.name).testClassesTaken shouldBe Set(orders)

          whenATestOfTheLedgerFails(build)

          Then("the summary line should count 2 of 5 suites as completed")
          summaryLineOf(build.finish()) should startWith("Suites: 2 of 5 completed,")
        }
      }

      Scenario("A nested suite that is not run counts only in the number of suites expected") {
        InMemoryBuild.within(coreTestRunning(ledgerClass.copy(nestedSuites = Seq(ledgerAudit))), apiTest, webTest) { build =>
          givenTheBackground(build)

          Given("`core.test` is running its only test class, `core.LedgerSpec`")
          build.startFirstTestClass(coreTest.name)

          // An in-memory test worker starts what a class has left only where a step asks it to.
          And("the only suite nested in `core.LedgerSpec`, `core.LedgerAuditSpec`, has not started")

          theTestsHaveNotStarted(And, build, apiTest, webTest)

          whenATestOfTheLedgerFails(build)

          Then("the summary line should count 1 of 2 suites as completed")
          summaryLineOf(build.finish()) should startWith("Suites: 1 of 2 completed,")
        }
      }

      Seq[(String, InMemoryTestClass, JsonOutputNode => JsonOutputNode)](
        ("the test `closes the ledger`", ledgerClass, _.descendantNamed("test", "closes the ledger")),
        (
          "the scope `at the end of the year`",
          ledgerClass.copy(scopes = Seq(ScopeOfTests("at the end of the year", Seq("archives the ledger")))),
          _.descendantNamed("scope", "at the end of the year")
        ),
        ("the nested suite `core.LedgerAuditSpec`", ledgerClass.copy(nestedSuites = Seq(ledgerAudit)), _.descendantNamed("suite", "LedgerAuditSpec"))
      ).foreach { (node, testClass, nodeIn) =>
        Scenario(s"What a failed test class has not started is shown as not run: $node") {
          InMemoryBuild.within(coreTestRunning(testClass), apiTest, webTest) { build =>
            givenTheBackground(build)

            givenTheLedgerIsRunning(build)

            And(s"$node of `core.LedgerSpec` has not started")

            whenATestOfTheLedgerFails(build)

            Then(s"the consolidated output should show $node as not run, with the reason halt on failure")
            build.finish()
            val shown = nodeIn(build.jsonRoot(report).moduleNode(coreTest.name))
            (shown.outcome, shown.reason) shouldBe ((Some("notRun"), Some("haltOnFailure")))

            But(s"the consolidated output should not show $node as failed")
            shown.failed shouldBe false
          }
        }
      }

      Scenario("A test that is not run counts only in the number of tests expected") {
        val threeTests = Seq("opens the ledger", "balances the ledger", "closes the ledger").map(TestName(_))
        InMemoryBuild.within(coreTestRunning(InMemoryTestClass(ledger, threeTests)), apiTest, webTest) { build =>
          givenTheBackground(build)

          Given("`core.test` is running the first of the 3 tests of its only test class, `core.LedgerSpec`")
          val worker = build.startFirstTestClass(coreTest.name)
          val firstTest = worker.startNextTest()

          theTestsHaveNotStarted(And, build, apiTest, webTest)

          When("that test of `core.LedgerSpec` fails")
          worker.fail(firstTest)

          Then("the summary line should count 1 of 3 tests as run")
          summaryLineOf(build.finish()) should include("Tests: 1 of 3 run:")
        }
      }

      Scenario("A test left unrun in a test class that aborted is shown as aborted") {
        InMemoryBuild.within(coreTestRunning(ledgerClass), apiTest, webTest) { build =>
          givenTheBackground(build)

          givenTheLedgerIsRunning(build)

          And("the test `closes the ledger` of `core.LedgerSpec` has not started")

          When("`core.LedgerSpec` aborts")
          build.selectedModule(coreTest.name).workerRunning(ledger).abortTestClass()

          theTestShouldBeShownAsAborted(build, "closes the ledger")
        }
      }

      Scenario("A test left unrun in a test class that ended before the failure is shown as aborted") {
        val statementClass = InMemoryTestClass(statement, Seq(TestName("prints a statement")))
        // Given its classes all at once, the test worker runs them in this order.
        InMemoryBuild.within(coreTestRunning(statementClass, ledgerClass).copy(testBatchFrameworkTasks = true), apiTest, webTest) { build =>
          givenTheBackground(build)

          Given("the test worker that is running `core.LedgerSpec` has finished `core.StatementSpec`")
          val worker = build.startFirstTestClass(coreTest.name)
          worker.completeTestClass()
          worker.startNextTestClass()
          (worker.testClassesStarted, worker.testClassRunning) shouldBe ((Seq(statement, ledger), Some(ledger)))

          // `completeTestClass` starts none of the class's tests.
          And("`core.StatementSpec` ended without running its test `prints a statement`")

          whenATestOfTheLedgerFails(build)

          theTestShouldBeShownAsAborted(build, "prints a statement")
        }
      }

      Scenario("The run of a failed test class is shown as stopped") {
        InMemoryBuild.within(coreTest, apiTest, webTest) { build =>
          givenTheBackground(build)

          givenTheLedgerIsRunning(build)

          whenATestOfTheLedgerFails(build)

          Then("the consolidated output should show the run of `core.LedgerSpec` as stopped")
          build.finish()
          build.jsonRoot(report).moduleNode(coreTest.name).runs.map(_.outcome) shouldBe Seq(Some("stopped"))
        }
      }
    }

    Rule("Halting on failure, `scalatest/test` checks every selected module") {

      def givenTheBackground(build: InMemoryBuild): Unit = {
        Given("Priya is running `scalatest/test` on `api.test` and `tool.test`, halting on failure")
        build.startScalatestTest("api.test", "tool.test", "--halt-on-failure", "-oH", "-fJ", report.toString)
      }

      Scenario("A module that `scalatest/test` cannot run is refused even where another check has failed") {
        InMemoryBuild.within(apiTest, toolTestOfAnotherRelease) { build =>
          givenTheBackground(build)

          theCheckFails(Given, build, apiTest, "the check of `api.test` has failed")

          // The build holds each check until a step ends it.
          And("`tool.test` has not been checked")

          When("the check of `tool.test` finds that `scalatest/test` cannot run it")
          build.run(build.selectedModule(toolTest.name).check)

          Then("`scalatest/test` should refuse `tool.test`, naming `api.test` as a module that cannot start")
          val run = build.finish()
          val (refused, cannotStart) = run.result.left.getOrElse("").linesIterator.toSeq.span(!_.endsWith("selected test modules cannot start:"))
          refused.mkString("\n") should include("tool.test depends on")
          cannotStart should contain("  api.test:")

          But("`scalatest/test` should not produce any consolidated output")
          (run.stdout, build.hasWritten(report)) shouldBe (("", false))
        }
      }

      Scenario("Every module whose check fails is shown as failed") {
        InMemoryBuild.within(apiTest, toolTest) { build =>
          givenTheBackground(build)

          theCheckFails(Given, build, toolTest, "the check of `tool.test` has failed")

          And("`api.test` has not been checked")

          theCheckFails(When, build, apiTest, "the check of `api.test` fails")

          Then("the consolidated output should show `tool.test` as failed")
          build.finish()
          build.jsonRoot(report).moduleNode(toolTest.name).failed shouldBe true

          And("the consolidated output should show `api.test` as failed")
          build.jsonRoot(report).moduleNode(apiTest.name).failed shouldBe true
        }
      }
    }

    Rule("The user chooses whether `scalatest/test` halts on failure") {

      Seq("once" -> 1, "twice" -> 2).foreach { (times, count) =>
        Scenario(s"`scalatest/test` halts on failure however often the user asks for it: $times") {
          InMemoryBuild.within(coreTest, webTest) { build =>
            Given(s"Priya is running `scalatest/test` on `core.test` and `web.test`, having asked $times for it to halt on failure")
            build.startScalatestTest(Seq("core.test", "web.test") ++ Seq.fill(count)("--halt-on-failure")*)
            build.runChecks()

            theTestsHaveNotStarted(And, build, webTest)

            whenATestFails(build, coreTest)

            theTestsShouldNotStart(Then, build, webTest)
          }
        }
      }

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
  private def theTestsHaveNotStarted(keyword: String => Unit, build: InMemoryBuild, modules: InMemoryTestModule*): Unit = {
    keyword(s"the tests of ${ modules.map(module => s"`${ module.name.value }`").mkString(" and ") } have not started")
    modules.flatMap(module => build.selectedModule(module.name).testClassesStarted) shouldBe empty
  }

  private def coreTestRunning(testClasses: InMemoryTestClass*): InMemoryTestModule = coreTest.copy(forkGroups = Seq(testClasses))

  private def givenTheLedgerIsRunning(build: InMemoryBuild): Unit = {
    Given("`core.test` is running the test class `core.LedgerSpec`")
    build.startFirstTestClass(coreTest.name).testClassRunning shouldBe Some(ledger)
  }

  private def theTestShouldBeShownAsAborted(build: InMemoryBuild, test: String): Unit = {
    Then(s"the consolidated output should show `$test` as aborted, with the reason not run")
    build.finish()
    val shown = build.jsonRoot(report).testNode(test)
    (shown.outcome, shown.reason) shouldBe ((Some("aborted"), Some("notRun")))
  }

  private def summaryLineOf(run: CommandRun): String = run.stdoutWithoutColourOrIndent.last

  private def theCheckFails(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule, step: String): Unit = {
    keyword(step)
    build.fail(build.selectedModule(module.name).check, "Resolution failed")
  }

  private def testClasses(names: TestClassName*): Seq[InMemoryTestClass] = names.map(InMemoryTestClass(_, tests = Seq(TestName("the only test"))))

  private def testClassesRunningIn(build: InMemoryBuild, module: InMemoryTestModule): Set[TestClassName] =
    build.selectedModule(module.name).testWorkers.flatMap(_.testClassRunning).toSet

  private def theTestClassIsWaiting(build: InMemoryBuild, module: InMemoryTestModule, testClass: TestClassName): Unit = {
    And(s"the test class `${ testClass.value }` is waiting")
    build.selectedModule(module.name).testClassesTaken should not contain testClass
  }

  private def whenATestOfTheLedgerFails(build: InMemoryBuild): Unit = {
    When("a test of `core.LedgerSpec` fails")
    val worker = build.selectedModule(coreTest.name).workerRunning(ledger)
    worker.fail(worker.startNextTest())
  }

  private def theTestClassShouldNotStart(build: InMemoryBuild, module: InMemoryTestModule, testClass: TestClassName): Unit = {
    Then(s"`${ testClass.value }` should not start")
    build.finish()
    build.selectedModule(module.name).testClassesStarted should not contain testClass
  }

  /**
   * An in-memory test worker finishes each class that it starts, so only the output shows whether `scalatest/test` let the
   * class finish.
   */
  private def theTestClassShouldFinish(build: InMemoryBuild, module: InMemoryTestModule, testClass: TestClassName): Unit = {
    Then(s"`${ testClass.value }` should finish")
    build.finish()
    build.jsonRoot(report).moduleNode(module.name).suiteNode(testClass).hasCompleted shouldBe true
  }

  private def theTestsShouldStart(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    keyword(s"the tests of `${ module.name.value }` should start")
    build.finish()
    build.selectedModule(module.name).testClassesStarted should not be empty
  }
}
