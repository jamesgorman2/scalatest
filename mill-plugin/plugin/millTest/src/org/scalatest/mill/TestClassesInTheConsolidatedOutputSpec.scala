package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class TestClassesInTheConsolidatedOutputSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  private val samples: ModuleName = ModuleName("samples")

  private val audit: InMemoryTestClass = classWithOneTest("samples.AuditSuite")

  private val invoice: InMemoryTestClass = classWithOneTest("samples.InvoiceSuite")

  private val ledger: InMemoryTestClass = classWithOneTest("samples.LedgerSuite")

  private val moduleWithLedger: InMemoryTestModule = InMemoryTestModule(samples, forkGroups = Seq(Seq(ledger)))

  private val jsonReport: os.SubPath = os.sub / "report.json"

  private def classWithOneTest(name: String): InMemoryTestClass = InMemoryTestClass(TestClassName(name), tests = Seq(TestName("the only test")))

  private def withCheckedModule(module: InMemoryTestModule)(test: InMemoryBuild => Unit): Unit =
    InMemoryBuild.within(module) { build =>
      build.startScalatestTest(module.name.value, "-fJ", jsonReport.toString)
      build.runChecks()
      test(build)
    }

  private def startOnlyTestWorker(build: InMemoryBuild): InMemoryTestWorker = {
    val worker = build.launchTestWorkers(samples).head
    worker.start()
    worker
  }

  private def whenTheTestWorkerDies(build: InMemoryBuild, worker: InMemoryTestWorker): JsonOutputNode = {
    When("the test worker dies")
    worker.die()
    build.finish()
    samplesNode(build)
  }

  private def samplesNode(build: InMemoryBuild): JsonOutputNode = build.jsonRoot(jsonReport).moduleNode(samples)

  private def onlyRunOf(module: JsonOutputNode): JsonOutputNode =
    module.runs match {
      case Seq(run) => run
      case runs => fail(s"expected one run of ${ module.name }, but found ${ runs.size }")
    }

  Feature("Test classes in the consolidated output") {

    Rule("A run that ran none of its test classes is shown") {

      Scenario("A run that completed without running any of its test classes is shown") {
        // Mill's test discovery leaves a `@DoNotDiscover` class out of the queue, but does not run for a worker that receives
        // all its test classes at once.
        val module = InMemoryTestModule(samples, forkGroups = Seq(Seq(invoice.copy(isDiscoverable = false))), testBatchFrameworkTasks = true)
        InMemoryBuild.within(module) { build =>
          Given("a test worker of `samples` received only `InvoiceSuite`")
          build.startScalatestTest(samples.value)
          build.runChecks()
          val worker = build.launchTestWorkers(samples).head
          worker.start()

          And("`InvoiceSuite` has the annotation `@DoNotDiscover`")

          When("the run of that test worker completes")
          worker.runToEnd()

          Then("the human-readable output should show the line of that run")
          build.finish().stdoutWithoutColourOrIndent should contain("Run 1:")
        }
      }
    }

    Rule("A test class that a run started on is shown in that run") {

      Scenario("A test class that ends its process as its suite is built is shown as incomplete") {
        withCheckedModule(moduleWithLedger) { build =>
          Given("a run of `samples` has started on `LedgerSuite`")
          val worker = startOnlyTestWorker(build)
          worker.reportStartOnNextTestClass()

          And("the run has not reported a suite of `LedgerSuite`")

          val module = whenTheTestWorkerDies(build, worker)

          Then("the consolidated output should show `LedgerSuite` in that run as aborted, with the reason incomplete")
          val ledgerNode = onlyRunOf(module).suiteNode(ledger.name)
          (ledgerNode.outcome, ledgerNode.reason) shouldBe ((Some("aborted"), Some("incomplete")))
        }
      }

      Scenario("A test class without a reported suite is shown in order of name among the run's suites") {
        // A worker that takes its test classes one at a time takes them in order of name, so it would not finish `AuditSuite` last.
        val batchModule = InMemoryTestModule(samples, forkGroups = Seq(Seq(ledger, audit, invoice)), testBatchFrameworkTasks = true)
        withCheckedModule(batchModule) { build =>
          Given("a run of `samples` has finished `LedgerSuite` and then `AuditSuite`")
          val worker = startOnlyTestWorker(build)
          Seq(ledger, audit).foreach { _ =>
            worker.startNextTestClass()
            worker.finishTestClass()
          }

          And("the run has started on `samples.InvoiceSuite`, without reporting a suite of it")
          worker.reportStartOnNextTestClass()

          val module = whenTheTestWorkerDies(build, worker)

          Then("the consolidated output should show `AuditSuite`, `LedgerSuite` and `samples.InvoiceSuite` in that run, in that order")
          onlyRunOf(module).contents.map(_.name) shouldBe Seq("AuditSuite", "LedgerSuite", "samples.InvoiceSuite")
        }
      }

      Scenario("A test class that runs in a wrapper suite is shown only as the wrapper suite") {
        val retrying = TestClassName("samples.RetryingSuite")
        withCheckedModule(InMemoryTestModule(samples, forkGroups = Seq(Seq(ledger.copy(wrapper = Some(retrying)))))) { build =>
          Given("a run of `samples` has started on `LedgerSuite`, which has the annotation `@WrapWith`")
          val worker = startOnlyTestWorker(build)

          And("the run has reported the wrapper suite of `LedgerSuite`, `RetryingSuite`")
          worker.startNextTestClass()

          val module = whenTheTestWorkerDies(build, worker)

          Then("the consolidated output should show `RetryingSuite` in that run")
          onlyRunOf(module).suiteNodes(retrying) should have size 1

          But("the consolidated output should not show `LedgerSuite`")
          module.suiteNodes(ledger.name) shouldBe empty
        }
      }
    }

    Rule("A test worker that dies affects only its own run") {

      Scenario("A run in another test worker keeps its results") {
        withCheckedModule(InMemoryTestModule(samples, forkGroups = Seq(Seq(ledger, invoice)), jobs = 2)) { build =>
          build.startTestClassInEachWorker(samples)
          val selected = build.selectedModule(samples)

          Given("one test worker of `samples` is running `LedgerSuite`")
          val ledgerWorker = selected.workerRunning(ledger.name)

          And("another test worker of `samples` has run every test of `InvoiceSuite`, which succeeded")
          val invoiceWorker = selected.workerRunning(invoice.name)
          invoice.tests.foreach(_ => invoiceWorker.succeed(invoiceWorker.startNextTest()))

          When("the test worker that is running `LedgerSuite` dies")
          ledgerWorker.die()
          build.finish()
          val (runsOfLedger, otherRuns) = samplesNode(build).runs.partition(_.suiteNodes(ledger.name).nonEmpty)

          Then("the consolidated output should show the run of `LedgerSuite` as aborted, with the reason process failed")
          runsOfLedger.map(run => (run.outcome, run.reason)) shouldBe Seq((Some("aborted"), Some("processFailed")))

          But("the consolidated output should show every test of `InvoiceSuite` as succeeded, in the other run")
          otherRuns.flatMap(_.suiteNodes(invoice.name)).flatMap(_.contents).map(test => (test.name, test.outcome)) shouldBe
            invoice.tests.map(test => (test.value, Some("succeeded")))
        }
      }
    }

    Rule("What a test worker printed before it died is shown on its run") {

      Scenario("What a test worker printed as it built a suite is shown on the run") {
        withCheckedModule(moduleWithLedger) { build =>
          Given("the run of a test worker of `samples` is building the suite of `LedgerSuite`")
          val worker = startOnlyTestWorker(build)
          worker.reportStartOnNextTestClass()

          And("the test worker has printed `loading the ledger`")
          worker.printLine("loading the ledger")

          val run = onlyRunOf(whenTheTestWorkerDies(build, worker))

          Then("the consolidated output should show `loading the ledger` on the run")
          run.capturedLines shouldBe Seq(CapturedIO.Stdout("loading the ledger\n"))

          But("the consolidated output should not show `loading the ledger` on `LedgerSuite`")
          run.suiteNode(ledger.name).capturedLines shouldBe empty
        }
      }
    }
  }
}
