package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class TestClassesInTheConsolidatedOutputSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers {

  private final case class FailureBeforeStart(description: String, module: InMemoryTestModule)(val occurIn: InMemoryBuild => Unit)

  private val samples: ModuleName = ModuleName("samples")

  private val audit: InMemoryTestClass = InMemoryTestClass.withOneTest(TestClassName("samples.AuditSuite"))

  private val invoice: InMemoryTestClass = InMemoryTestClass.withOneTest(TestClassName("samples.InvoiceSuite"))

  private val ledger: InMemoryTestClass = InMemoryTestClass.withOneTest(TestClassName("samples.LedgerSuite"))

  // A test worker that takes its test classes from a queue takes them in order of name.
  private val ledgerBeforeInvoice: InMemoryTestClass = InMemoryTestClass.withOneTest(TestClassName("books.LedgerSuite"))

  private val moduleWithLedger: InMemoryTestModule = moduleOf(ledger)

  private val jsonReport: os.SubPath = os.sub / "report.json"

  private val failuresBeforeStart: Seq[FailureBeforeStart] = Seq(
    FailureBeforeStart("the test worker that took `InvoiceSuite` from the queue dies", moduleOf(invoice)) { build =>
      startOnlyTestWorker(build).die()
    },
    FailureBeforeStart("the test worker that received every test class of `samples` at once dies", batchModuleOf(ledger, invoice)) { build =>
      startOnlyTestWorker(build).die()
    },
    FailureBeforeStart("the last test worker of `samples` dies, leaving `InvoiceSuite` in the queue", moduleOf(audit, invoice)) { build =>
      startOnlyTestWorker(build).die()
    },
    FailureBeforeStart("the process of the test worker that took `InvoiceSuite` ends before its run starts", moduleOf(invoice)) { build =>
      build.launchTestWorkers(samples).head.exitBeforeRunStarts()
    },
    FailureBeforeStart("Mill cannot start the test worker of `InvoiceSuite`", moduleOf(invoice)) { build =>
      build.launchTestWorkers(samples).head.failToLaunch(new IllegalStateException("the arguments of the test worker cannot be written"))
    },
    FailureBeforeStart(
      "`samples` fails before it starts a test worker, as two of its fork groups share a folder",
      InMemoryTestModule(samples, forkGroups = Seq(Seq(invoice), Seq(invoice)))
    ) { build =>
      build.run(build.selectedModule(samples).testRun)
    },
    FailureBeforeStart(
      "the files of the fork group of `InvoiceSuite` cannot be written",
      InMemoryTestModule(samples, forkGroups = Seq(Seq(ledger), Seq(invoice)), forkGroupNotWritten = Some(ForkGroup.at(1)))
    ) { build =>
      build.run(build.selectedModule(samples).testRun)
    },
    FailureBeforeStart("an error in Mill's process ends `samples` before the run of its test worker ends", moduleOf(invoice)) { build =>
      startOnlyTestWorker(build)
      build.selectedModule(samples).failWhileWaitingForAWorker(new OutOfMemoryError("Java heap space"))
    }
  )

  private def moduleOf(testClasses: InMemoryTestClass*): InMemoryTestModule = InMemoryTestModule(samples, forkGroups = Seq(testClasses))

  private def batchModuleOf(testClasses: InMemoryTestClass*): InMemoryTestModule = moduleOf(testClasses*).copy(testBatchFrameworkTasks = true)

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

  /** The worker, whose process goes on running, is still in the first test of `LedgerSuite`. */
  private def givenTheLogEndedEarly(build: InMemoryBuild): InMemoryTestWorker = {
    Given("the test event log of a run of `samples` ended early, while `LedgerSuite` was running")
    val worker = build.startFirstTestClass(samples)
    worker.startNextTest()
    worker.stopRecording()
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

  private def outcomesDirectlyBelow(module: JsonOutputNode, testClass: InMemoryTestClass): Seq[(Option[String], Option[String])] =
    module.suiteNodesDirectlyBelow(testClass.name).map(node => (node.outcome, node.reason))

  private def takeNextTestClassAfterFinishing(worker: InMemoryTestWorker): Unit = {
    worker.finishTestClass()
    if (!worker.takeNextTestClass()) fail(s"no test class was left for the worker of ${ worker.directory } to take")
  }

  private def whenTheLastTestWorkerLeavesInvoiceSuiteInTheQueue(build: InMemoryBuild, worker: InMemoryTestWorker): JsonOutputNode = {
    When("the last test worker of `samples` ends normally, leaving `InvoiceSuite` in the queue")
    worker.failToTakeLaterTestClasses()
    worker.runToEnd()
    build.finish()
    samplesNode(build)
  }

  private def stopRunDuringTestClass(worker: InMemoryTestWorker): Unit = {
    worker.startNextTest()
    worker.requestStop()
  }

  Feature("Test classes in the consolidated output") {

    Rule("A test class that no run ran is shown directly under its module") {

      failuresBeforeStart.foreach { failure =>
        Scenario(s"A test class that a failure kept from starting is shown with the reason could not start: ${ failure.description }") {
          withCheckedModule(failure.module) { build =>
            Given("no run of `samples` has started on `InvoiceSuite`")

            When(failure.description)
            failure.occurIn(build)
            build.finish()
            val module = samplesNode(build)

            Then("the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason could not start")
            outcomesDirectlyBelow(module, invoice) shouldBe Seq((Some("notRun"), Some("couldNotStart")))

            But("the consolidated output should not show `InvoiceSuite` as failed")
            module.suiteNodes(invoice.name).map(_.failed) shouldBe Seq(false)
          }
        }
      }

      Seq("takes its test classes one at a time" -> false, "received all its test classes at once" -> true).foreach { (howItGetsClasses, isBatch) =>
        Scenario(s"A test class that a stopped run did not start on is shown with the reason run stopped: the test worker $howItGetsClasses") {
          withCheckedModule(moduleOf(ledgerBeforeInvoice, invoice).copy(testBatchFrameworkTasks = isBatch)) { build =>
            Given(s"the test worker of `samples` $howItGetsClasses")
            val worker = build.startFirstTestClass(samples)

            And("`InvoiceSuite` is the next test class of that test worker")

            When("`LedgerSuite` stops the run")
            stopRunDuringTestClass(worker)
            build.finish()
            val module = samplesNode(build)

            Then("the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason run stopped")
            outcomesDirectlyBelow(module, invoice) shouldBe Seq((Some("notRun"), Some("runStopped")))

            But("the consolidated output should not show `InvoiceSuite` as failed")
            module.suiteNodes(invoice.name).map(_.failed) shouldBe Seq(false)
          }
        }
      }

      Scenario("A test class that a completed run did not start on is not shown") {
        withCheckedModule(batchModuleOf(ledger, invoice.copy(isDiscoverable = false))) { build =>
          Given("the test worker of `samples` received `LedgerSuite` and `InvoiceSuite` at once")
          val worker = startOnlyTestWorker(build)

          And("`InvoiceSuite` has the annotation `@DoNotDiscover`")

          When("the run completes, with every test of `LedgerSuite` succeeded")
          worker.runToEnd()
          val run = build.finish()

          Then("the consolidated output should not show `InvoiceSuite`")
          samplesNode(build).suiteNodes(invoice.name) shouldBe empty

          And("the test command should succeed")
          run.result shouldBe Right(())
        }
      }
    }

    Rule("A test class that cannot be accounted for fails its module") {

      Scenario("A test class that cannot be accounted for is named in a failure of its module") {
        withCheckedModule(moduleOf(invoice)) { build =>
          Given("a test worker of `samples` has taken `InvoiceSuite`")
          val worker = startOnlyTestWorker(build)

          And("the claim files of that test worker cannot be read")
          worker.makeClaimFilesUnreadable()

          When("the test worker dies before its run starts on `InvoiceSuite`")
          worker.die()
          build.finish()
          val module = samplesNode(build)

          Then("the consolidated output should show a failure of `samples` that names `InvoiceSuite`")
          exactly(1, module.failureMessages) should include(invoice.name.value)

          But("the consolidated output should not show `InvoiceSuite` as not run")
          module.suiteNodes(invoice.name).map(_.outcome) should not contain Some("notRun")
        }
      }
    }

    Rule("A test class that could not start fails its module where nothing else has failed") {

      Scenario("A test class that no test worker took is named in a failure of its module") {
        withCheckedModule(moduleOf(ledgerBeforeInvoice, invoice)) { build =>
          Given("every test of `samples` that has run has succeeded")
          val worker = build.startFirstTestClass(samples)
          worker.finishTestClass()

          val module = whenTheLastTestWorkerLeavesInvoiceSuiteInTheQueue(build, worker)

          Then("the consolidated output should show a failure of `samples` that names `InvoiceSuite`")
          exactly(1, module.failureMessages) should include(invoice.name.value)

          And("the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason could not start")
          outcomesDirectlyBelow(module, invoice) shouldBe Seq((Some("notRun"), Some("couldNotStart")))
        }
      }

      Scenario("A test class that no test worker took is not named in a failure of a module that has already failed") {
        withCheckedModule(moduleOf(ledgerBeforeInvoice, invoice)) { build =>
          Given("a test of `LedgerSuite` in `samples` has failed")
          val worker = build.startFirstTestClass(samples)
          worker.fail(worker.startNextTest())

          val module = whenTheLastTestWorkerLeavesInvoiceSuiteInTheQueue(build, worker)

          Then("the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason could not start")
          outcomesDirectlyBelow(module, invoice) shouldBe Seq((Some("notRun"), Some("couldNotStart")))

          But("the consolidated output should not show a failure of `samples` that names `InvoiceSuite`")
          no(module.failureMessages) should include(invoice.name.value)
        }
      }
    }

    Rule("A test class is shown once") {

      Scenario("A test class that ran as a nested suite is not shown again under its module") {
        val ledgerWithNestedInvoice = ledger.copy(nestedSuites = Seq(NestedSuite(invoice.name.value, invoice.tests.map(_.value))))
        withCheckedModule(batchModuleOf(ledgerWithNestedInvoice, invoice)) { build =>
          Given("a run of `samples` has run `InvoiceSuite` as a nested suite of `LedgerSuite`")
          val worker = build.startFirstTestClass(samples)
          worker.finishTestClass()

          And("the run has not started on `InvoiceSuite`")

          val module = whenTheTestWorkerDies(build, worker)

          Then("the consolidated output should show `InvoiceSuite` in `LedgerSuite`")
          module.suiteNode(ledger.name).suiteNodes(invoice.name) should have size 1

          But("the consolidated output should not show `InvoiceSuite` directly under `samples`")
          module.suiteNodesDirectlyBelow(invoice.name) shouldBe empty
        }
      }

      Scenario("A test class that two test workers took is shown only in the run that ran it") {
        withCheckedModule(moduleOf(audit, invoice).copy(jobs = 2)) { build =>
          build.startTestClassInEachWorker(samples)
          val selected = build.selectedModule(samples)
          val (firstWorker, secondWorker) = (selected.workerRunning(invoice.name), selected.workerRunning(audit.name))

          Given("two test workers of `samples` have both taken `InvoiceSuite`")
          firstWorker.returnToQueue(invoice.name)
          takeNextTestClassAfterFinishing(secondWorker)

          And("the run of the first test worker has finished `InvoiceSuite`")
          firstWorker.finishTestClass()

          When("the second test worker dies before its run starts on `InvoiceSuite`")
          secondWorker.die()
          build.finish()
          val module = samplesNode(build)

          Then("the consolidated output should show `InvoiceSuite` once, in the run of the first test worker")
          module.suiteNodes(invoice.name) should have size 1
          module.runs(firstWorker.worker.index.value).suiteNodes(invoice.name) should have size 1
        }
      }

      Scenario("A test class that two test workers took is shown once if neither ran it") {
        withCheckedModule(moduleOf(ledgerBeforeInvoice, audit, invoice).copy(jobs = 2)) { build =>
          build.startTestClassInEachWorker(samples)
          val selected = build.selectedModule(samples)
          val (firstWorker, secondWorker) = (selected.workerRunning(ledgerBeforeInvoice.name), selected.workerRunning(audit.name))

          Given("two test workers of `samples` have both taken `InvoiceSuite`")
          stopRunDuringTestClass(firstWorker)
          takeNextTestClassAfterFinishing(firstWorker)
          firstWorker.returnToQueue(invoice.name)
          takeNextTestClassAfterFinishing(secondWorker)

          And("the run of the first test worker has stopped without starting on `InvoiceSuite`")
          firstWorker.runToEnd()

          When("the second test worker dies before its run starts on `InvoiceSuite`")
          secondWorker.die()
          build.finish()
          val module = samplesNode(build)

          Then("the consolidated output should show `InvoiceSuite` once, directly under `samples`")
          module.suiteNodes(invoice.name) should have size 1
          module.suiteNodesDirectlyBelow(invoice.name) should have size 1

          And("the consolidated output should show `InvoiceSuite` as not run, with the reason could not start")
          outcomesDirectlyBelow(module, invoice) shouldBe Seq((Some("notRun"), Some("couldNotStart")))
        }
      }
    }

    Rule("A run that ran none of its test classes is shown") {

      Scenario("A run that completed without running any of its test classes is shown") {
        // Mill's test discovery leaves a `@DoNotDiscover` class out of the queue, but does not run for a worker that receives
        // all its test classes at once.
        val module = batchModuleOf(invoice.copy(isDiscoverable = false))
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
        // Only a batch worker can finish `LedgerSuite` before `AuditSuite`. Any other in-memory worker takes its test classes
        // in order of name.
        val batchModule = batchModuleOf(ledger, audit, invoice)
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
        withCheckedModule(moduleOf(ledger.copy(wrapper = Some(retrying)))) { build =>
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

    Rule("Where a run's test event log is lost, the worker's result decides what ran") {

      val closes = TestName("closes")
      val ledgerWithTwoTests = ledgerBeforeInvoice.copy(tests = Seq(TestName("opens"), closes))
      val nodesNotLogged = Seq[(String, JsonOutputNode => Seq[JsonOutputNode])](
        "the test class `InvoiceSuite`" -> (_.suiteNodes(invoice.name)),
        "the test \"closes\" of `LedgerSuite`" -> (_.suiteNodes(ledgerWithTwoTests.name).flatMap(_.contents).filter(_.name == closes.value))
      )

      nodesNotLogged.foreach { (node, nodesIn) =>
        Scenario(s"What the worker's result names is shown in the run as incomplete: $node") {
          withCheckedModule(moduleOf(ledgerWithTwoTests, invoice)) { build =>
            val worker = givenTheLogEndedEarly(build)

            Given(s"the test event log does not show $node running")

            When(s"the test worker gives Mill a result that names $node")
            worker.runToEnd()
            build.finish()

            Then(s"the consolidated output should show $node in that run as aborted, with the reason incomplete")
            nodesIn(onlyRunOf(samplesNode(build))).map(shown => (shown.outcome, shown.reason)) shouldBe Seq((Some("aborted"), Some("incomplete")))
          }
        }
      }

      nodesNotLogged.foreach { (node, nodesIn) =>
        Scenario(s"What the worker's result does not name is shown as not run: $node") {
          withCheckedModule(moduleOf(ledgerWithTwoTests, invoice)) { build =>
            val worker = givenTheLogEndedEarly(build)

            Given(s"the test event log does not show $node running")

            When(s"the test worker gives Mill a result that does not name $node")
            // `LedgerSuite` stops the run, so nothing else in the run starts.
            worker.requestStop()
            worker.runToEnd()
            build.finish()

            Then(s"the consolidated output should show $node as not run, with the reason could not start")
            nodesIn(samplesNode(build)).map(shown => (shown.outcome, shown.reason)) shouldBe Seq((Some("notRun"), Some("couldNotStart")))
          }
        }
      }
    }

    Rule("A test worker that dies affects only its own run") {

      Scenario("A run in another test worker keeps its results") {
        withCheckedModule(moduleOf(ledger, invoice).copy(jobs = 2)) { build =>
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
          val testsShown = for {
            run <- otherRuns
            suite <- run.suiteNodes(invoice.name)
            test <- suite.contents
          } yield (test.name, test.outcome)
          testsShown shouldBe invoice.tests.map(test => (test.value, Some("succeeded")))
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
