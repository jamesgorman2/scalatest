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

  private final case class Example(description: String, coreTest: InMemoryTestModule = coreTest, testArguments: Seq[String] = Nil)(
      val runIn: InMemoryBuild => Unit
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

  private val toolTestWithAnotherScalaTestVersion: InMemoryTestModule =
    toolTest.copy(scalaTestDependency = ResolvedDependency.pluginScalaTestVersion.copy(version = LibraryVersion("3.2.19")))

  private val ledgerClass: InMemoryTestClass = InMemoryTestClass(ledger, Seq("opens the ledger", "closes the ledger").map(TestName(_)))

  private val ledgerAudit: NestedSuite = NestedSuite("core.LedgerAuditSpec", Seq("audits the ledger"))

  private val jsonReport: os.SubPath = os.sub / "report.json"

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

  private val passingOutcomes: Seq[Example] = Seq(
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

    Rule("`scalatest/test` halts after it finds a failure") {

      def givenTheBackground(build: InMemoryBuild, testArguments: Seq[String]): Unit = {
        Given("Priya is running `scalatest/test` on `core.test` and `web.test`, halting on failure")
        build.startScalatestTest(Seq("core.test", "web.test", "--halt-on-failure") ++ testArguments*)

        theTestsHaveNotStarted(And, build, webTest)
      }

      failures.foreach { failure =>
        Scenario(s"A failure of any kind stops another module's tests from starting: ${ failure.description }") {
          InMemoryBuild.within(failure.coreTest, webTest) { build =>
            givenTheBackground(build, failure.testArguments)

            When(failure.description)
            failure.runIn(build)

            theTestsShouldNotStart(Then, build, webTest)
          }
        }
      }

      passingOutcomes.foreach { outcome =>
        Scenario(s"An outcome that is not a failure lets another module's tests start: ${ outcome.description }") {
          InMemoryBuild.within(outcome.coreTest, webTest) { build =>
            givenTheBackground(build, outcome.testArguments)

            When(outcome.description)
            outcome.runIn(build)

            theTestsShouldStart(Then, build, webTest)
          }
        }
      }
    }

    Rule("After `scalatest/test` halts, waiting test classes do not start, and running test classes finish unless they have failed") {

      def givenTheBackground(build: InMemoryBuild): Unit = {
        Given("Priya is running `scalatest/test` on `core.test` and `api.test`, halting on failure")
        build.startScalatestTest("core.test", "api.test", "--halt-on-failure", "-fJ", jsonReport.toString)
        build.runChecks()
      }

      Seq((coreTest, invoice), (apiTest, orders)).foreach { (module, testClass) =>
        Scenario(s"A running test class finishes even if another test class fails: `${ testClass.value }`") {
          InMemoryBuild.within(coreTest.copy(forkGroups = Seq(testClasses(invoice, ledger)), jobs = 2), apiTest) { build =>
            givenTheBackground(build)

            Given("`core.test` is running the test classes `core.LedgerSpec` and `core.InvoiceSpec`")
            build.startTestClassInEachWorker(coreTest.name)
            testClassesRunningIn(build, coreTest) shouldBe Set(ledger, invoice)

            And("`api.test` is running the test class `api.OrdersSpec`")
            build.startTestClassInEachWorker(apiTest.name)
            testClassesRunningIn(build, apiTest) shouldBe Set(orders)

            whenATestOfTheLedgerFails(build)
            // End the ledger's worker first, so that `core.test` then waits only for the invoice's worker. `finish` alone would
            // end the invoice's worker first.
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

          Then("the test workers of the second fork group should not start")
          build.finish()
          workersOf(1).map(_.hasStarted) shouldBe Seq(false)
        }
      }

      Scenario("A running test worker that received all its test classes at once runs them all") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds)), testBatchFrameworkTasks = true)) { build =>
          givenTheBackground(build)

          Given("`api.test` sets `testBatchFrameworkTasks`")

          And("the test worker of `api.test` received the test classes `api.OrdersSpec` and `api.RefundsSpec`")
          build.startTestClassInEachWorker(apiTest.name)
          build.selectedModule(apiTest.name).assignedTestClasses shouldBe Set(orders, refunds)

          And("the test worker is running `api.OrdersSpec`")
          testClassesRunningIn(build, apiTest) shouldBe Set(orders)

          whenATestFails(build, coreTest)

          theTestClassShouldFinish(build, apiTest, refunds)
        }
      }
    }

    Rule("What `scalatest/test` reports after it halts") {

      def givenTheBackground(build: InMemoryBuild): Unit = {
        Given("Priya is running `scalatest/test` on `core.test`, `api.test` and `web.test`, halting on failure")
        build.startScalatestTest("core.test", "api.test", "web.test", "--halt-on-failure", "-oH", "-fJ", jsonReport.toString)
        build.runChecks()
      }

      Scenario("A module that has not started when `scalatest/test` halts is shown as not run") {
        InMemoryBuild.within(coreTest, apiTest, webTest) { build =>
          givenTheBackground(build)

          theTestsHaveNotStarted(Given, build, webTest)

          whenATestFails(build, coreTest)

          Then("the consolidated output should show `web.test` as not run, with the reason halt on failure")
          build.finish()
          val webTestNode = build.jsonRoot(jsonReport).moduleNode(webTest.name)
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
          val refundsNode = build.jsonRoot(jsonReport).moduleNode(apiTest.name).suiteNode(refunds)
          (refundsNode.outcome, refundsNode.reason) shouldBe ((Some("notRun"), Some("haltOnFailure")))
        }
      }

      Seq("takes its test classes one at a time" -> false, "received all its test classes at once" -> true).foreach { (howItGetsClasses, isBatch) =>
        Scenario(s"After a test class fails, the next test class of its test worker is shown once as not run: the test worker $howItGetsClasses") {
          val coreTestWithTwoClasses = coreTest.copy(forkGroups = Seq(testClasses(ledger, statement)), testBatchFrameworkTasks = isBatch)
          InMemoryBuild.within(coreTestWithTwoClasses, apiTest, webTest) { build =>
            givenTheBackground(build)

            Given(s"the test worker that is running `core.LedgerSpec` $howItGetsClasses")
            val worker = build.startFirstTestClass(coreTest.name)
            (worker.testClassRunning, worker.assignedTestClasses.contains(statement)) shouldBe ((Some(ledger), isBatch))

            And("`core.StatementSpec` is the next test class of that test worker")

            When("a test of `core.LedgerSpec` fails")
            // The worker reaches its next test class before `scalatest/test` finds the failure and drains the queues.
            worker.eventLog.withReaderPaused {
              worker.fail(worker.startNextTest())
              worker.finishTestClass()
              worker.startNextTestClass() shouldBe true
            }

            Then("the consolidated output should show `core.StatementSpec` once under `core.test` as not run, with the reason halt on failure")
            build.finish()
            build.jsonRoot(jsonReport).moduleNode(coreTest.name).suiteNodes(statement).map(node => (node.outcome, node.reason)) shouldBe
              Seq((Some("notRun"), Some("haltOnFailure")))
          }
        }
      }

      Seq[(String, InMemoryTestWorker => Unit, InMemoryTestWorker => Unit)](
        ("the test worker dies before its run starts on `core.StatementSpec`", _ => (), _.die()),
        (
          "the run does not start on `core.StatementSpec`, as its test event log ends early during `core.LedgerSpec`",
          _.stopRecording(),
          _.startNextTestClass()
        )
      ).foreach { (failure, duringTheLedger, afterTheStatementIsTaken) =>
        Scenario(s"A test class that its own test worker's failure kept from starting is shown with the reason could not start: $failure") {
          InMemoryBuild.within(coreTestRunning(testClasses(ledger, statement)*), apiTest, webTest) { build =>
            givenTheBackground(build)

            // A test worker takes a test class only after it has finished the one before, so a log that ends early during
            // `core.LedgerSpec` ends before this step.
            Given("the test worker of `core.test` has taken the test class `core.StatementSpec`")
            val worker = build.startFirstTestClass(coreTest.name)
            duringTheLedger(worker)
            worker.finishTestClass()
            worker.takeNextTestClass()

            When(failure)
            afterTheStatementIsTaken(worker)

            Then("the consolidated output should show `core.StatementSpec` directly under `core.test` as not run, with the reason could not start")
            build.finish()
            build.jsonRoot(jsonReport).moduleNode(coreTest.name).suiteNodesDirectlyBelow(statement).map(node => (node.outcome, node.reason)) shouldBe
              Seq((Some("notRun"), Some("couldNotStart")))
          }
        }
      }

      Scenario("The failure of `scalatest/test` names only the modules that failed") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds))), webTest) { build =>
          givenTheBackground(build)

          Given("the test class `api.RefundsSpec` of `api.test` is waiting")
          build.startFirstTestClass(apiTest.name).assignedTestClasses should not contain refunds

          theTestsHaveNotStarted(And, build, webTest)

          whenATestFails(build, coreTest)

          Then("`scalatest/test` should fail, naming only `core.test`")
          build.finish().testModulesNamedInFailure shouldBe Seq("core.test")
        }
      }

      Scenario("A started module is not shown as failed even if all its test classes are waiting when `scalatest/test` halts") {
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders, refunds))), webTest) { build =>
          givenTheBackground(build)

          Given("the tests of `api.test` have started")
          build.launchTestWorkers(apiTest.name) should not be empty

          And("every test class of `api.test` is waiting")
          build.selectedModule(apiTest.name).assignedTestClasses shouldBe empty

          whenATestFails(build, coreTest)

          Then("the consolidated output should show every test class of `api.test` as not run")
          build.finish()
          val apiTestNode = build.jsonRoot(jsonReport).moduleNode(apiTest.name)
          Seq(orders, refunds).map(apiTestNode.suiteNode(_).outcome) shouldBe Seq(Some("notRun"), Some("notRun"))

          But("the consolidated output should not show `api.test` as failed")
          apiTestNode.failed shouldBe false
        }
      }

      Scenario("A test class that is not run counts only towards the expected number of suites") {
        val waiting = Seq("api.PaymentsSpec", "api.RefundsSpec", "api.ReturnsSpec").map(TestClassName(_))
        InMemoryBuild.within(coreTest, apiTest.copy(forkGroups = Seq(testClasses(orders +: waiting*))), webTest) { build =>
          givenTheBackground(build)

          Given("`core.test` is running its only test class, `core.LedgerSpec`")
          build.startFirstTestClass(coreTest.name).testClassRunning shouldBe Some(ledger)

          And("`api.test` is running the test class `api.OrdersSpec`")
          build.startFirstTestClass(apiTest.name).testClassRunning shouldBe Some(orders)

          And("3 more test classes of `api.test` are waiting")
          build.selectedModule(apiTest.name).assignedTestClasses shouldBe Set(orders)

          whenATestOfTheLedgerFails(build)

          Then("the summary line should count 2 of 5 suites as completed")
          summaryLineOf(build.finish()) should startWith("Suites: 2 of 5 completed,")
        }
      }

      Scenario("A nested suite that is not run counts only towards the expected number of suites") {
        InMemoryBuild.within(coreTestRunning(ledgerClass.copy(nestedSuites = Seq(ledgerAudit))), apiTest, webTest) { build =>
          givenTheBackground(build)

          Given("`core.test` is running its only test class, `core.LedgerSpec`")
          build.startFirstTestClass(coreTest.name)

          // The in-memory test worker does not start the nested suite until a step tells it to.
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
          ledgerClass.copy(scopes = Seq(TestScope("at the end of the year", Seq("archives the ledger")))),
          _.descendantNamed("scope", "at the end of the year")
        ),
        ("the nested suite `core.LedgerAuditSpec`", ledgerClass.copy(nestedSuites = Seq(ledgerAudit)), _.descendantNamed("suite", "LedgerAuditSpec"))
      ).foreach { (node, testClass, findNode) =>
        Scenario(s"In a failed test class, a part that did not start is shown as not run: $node") {
          InMemoryBuild.within(coreTestRunning(testClass), apiTest, webTest) { build =>
            givenTheBackground(build)

            givenTheLedgerIsRunning(build)

            And(s"$node of `core.LedgerSpec` has not started")

            whenATestOfTheLedgerFails(build)

            Then(s"the consolidated output should show $node as not run, with the reason halt on failure")
            build.finish()
            val shownNode = findNode(build.jsonRoot(jsonReport).moduleNode(coreTest.name))
            (shownNode.outcome, shownNode.reason) shouldBe ((Some("notRun"), Some("haltOnFailure")))

            But(s"the consolidated output should not show $node as failed")
            shownNode.failed shouldBe false
          }
        }
      }

      Scenario("A test that is not run counts only towards the expected number of tests") {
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

      Seq[(String, InMemoryTestWorker => Unit)](
        "before any of its tests has failed" -> (_ => ()),
        "after one of its tests has failed" -> (worker => worker.fail(worker.startNextTest()))
      ).foreach { (moment, untilThen) =>
        Scenario(s"In a test class that aborted, a test that did not run is shown with the reason could not start: $moment") {
          InMemoryBuild.within(coreTestRunning(ledgerClass), apiTest, webTest) { build =>
            givenTheBackground(build)

            givenTheLedgerIsRunning(build)

            And("the test `closes the ledger` of `core.LedgerSpec` has not started")

            When(s"`core.LedgerSpec` aborts $moment")
            val worker = build.selectedModule(coreTest.name).workerRunning(ledger)
            untilThen(worker)
            worker.abortTestClass()

            Then("the consolidated output should show `closes the ledger` as not run, with the reason could not start")
            build.finish()
            val shownNode = build.jsonRoot(jsonReport).testNode("closes the ledger")
            (shownNode.outcome, shownNode.reason) shouldBe ((Some("notRun"), Some("couldNotStart")))
          }
        }
      }

      Scenario("In a test class that ended before the failure, a test that did not run is shown as aborted") {
        val statementClass = InMemoryTestClass(statement, Seq(TestName("prints a statement")))
        // A test worker that receives all its classes at once runs them in this order.
        InMemoryBuild.within(coreTestRunning(statementClass, ledgerClass).copy(testBatchFrameworkTasks = true), apiTest, webTest) { build =>
          givenTheBackground(build)

          Given("the test worker that is running `core.LedgerSpec` has finished `core.StatementSpec`")
          val worker = build.startFirstTestClass(coreTest.name)
          worker.completeTestClass()
          worker.startNextTestClass()
          (worker.testClassesStarted, worker.testClassRunning) shouldBe ((Seq(statement, ledger), Some(ledger)))

          // `completeTestClass` does not start the tests of the class.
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
          build.jsonRoot(jsonReport).moduleNode(coreTest.name).runs.map(_.outcome) shouldBe Seq(Some("stopped"))
        }
      }
    }

    Rule("When `scalatest/test` halts on failure, it checks every selected module") {

      def givenTheBackground(build: InMemoryBuild): Unit = {
        Given("Priya is running `scalatest/test` on `api.test` and `tool.test`, halting on failure")
        build.startScalatestTest("api.test", "tool.test", "--halt-on-failure", "-oH", "-fJ", jsonReport.toString)
      }

      Scenario("`scalatest/test` fails without consolidated output where it cannot run a module, even if another check has failed") {
        InMemoryBuild.within(apiTest, toolTestWithAnotherScalaTestVersion) { build =>
          givenTheBackground(build)

          theCheckFails(Given, build, apiTest, "the check of `api.test` has failed")

          // The build does not run a check until a step tells it to.
          And("`tool.test` has not been checked")

          When("the check of `tool.test` finds that `scalatest/test` cannot run it")
          build.run(build.selectedModule(toolTest.name).check)

          Then("`scalatest/test` should fail, naming `tool.test` as a module that it cannot run and `api.test` as a module whose check failed")
          val run = build.finish()
          val (cannotRun, cannotStart) = run.result.left.getOrElse("").linesIterator.toSeq.span(!_.endsWith("selected test modules cannot start:"))
          cannotRun.mkString("\n") should include("tool.test depends on")
          cannotStart should contain("  api.test:")

          But("`scalatest/test` should not produce any consolidated output")
          (run.stdout, build.hasWritten(jsonReport)) shouldBe (("", false))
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
          build.jsonRoot(jsonReport).moduleNode(toolTest.name).failed shouldBe true

          And("the consolidated output should show `api.test` as failed")
          build.jsonRoot(jsonReport).moduleNode(apiTest.name).failed shouldBe true
        }
      }
    }

    Rule("The user chooses whether `scalatest/test` halts on failure") {

      Seq("once" -> 1, "twice" -> 2).foreach { (times, count) =>
        Scenario(s"`scalatest/test` halts on failure no matter how many times the user asks for it: $times") {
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

      Scenario("When `scalatest/test` does not halt on failure, it starts another module's tests after a failure") {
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
    val shownNode = build.jsonRoot(jsonReport).testNode(test)
    (shownNode.outcome, shownNode.reason) shouldBe ((Some("aborted"), Some("notRun")))
  }

  private def summaryLineOf(run: CommandRun): String = run.stdoutWithoutColourOrIndent.last

  private def theCheckFails(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule, step: String): Unit = {
    keyword(step)
    build.fail(build.selectedModule(module.name).check, "Resolution failed")
  }

  private def testClasses(names: TestClassName*): Seq[InMemoryTestClass] = names.map(InMemoryTestClass.withOneTest(_))

  private def testClassesRunningIn(build: InMemoryBuild, module: InMemoryTestModule): Set[TestClassName] =
    build.selectedModule(module.name).testWorkers.flatMap(_.testClassRunning).toSet

  private def theTestClassIsWaiting(build: InMemoryBuild, module: InMemoryTestModule, testClass: TestClassName): Unit = {
    And(s"the test class `${ testClass.value }` is waiting")
    build.selectedModule(module.name).assignedTestClasses should not contain testClass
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

  // An in-memory test worker always finishes a class that it starts. Only the output shows if `scalatest/test` waited for the
  // class to finish.
  private def theTestClassShouldFinish(build: InMemoryBuild, module: InMemoryTestModule, testClass: TestClassName): Unit = {
    Then(s"`${ testClass.value }` should finish")
    build.finish()
    build.jsonRoot(jsonReport).moduleNode(module.name).suiteNode(testClass).hasCompleted shouldBe true
  }

  private def theTestsShouldStart(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    keyword(s"the tests of `${ module.name.value }` should start")
    build.finish()
    build.selectedModule(module.name).testClassesStarted should not be empty
  }
}
