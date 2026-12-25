package org.scalatest.consolidation.testresults.state

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleRollUpSpec extends AnyWordSpec with should.Matchers with StateBuilders with ModuleRuns {

  private val onlyAScopeRuns: Seq[String] =
    Seq(
      """|structure
         |  suite "CalculatorSuite", class "samples.CalculatorSuite"
         |    scope "A calculator", label "A calculator"""",
      """|suite "CalculatorSuite": SuiteStarting
         |scope "A calculator": ScopeOpened
         |scope "A calculator": ScopeClosed
         |suite "CalculatorSuite": SuiteCompleted""",
      runCompletes
    )

  "A module" when {
    "ended without being started" should {
      "have an end time and no start time" in {
        val clock = clockAt(0L)
        val consolidation = started(clock)
        clock.setTo(2750L)
        consolidation.module(core).end()
        consolidation.state.coreTest.duration shouldBe TimeRange(None, at(2750L))
      }
    }

    "one of its runs has a failure attached" should {
      "have failed, with no outcome of its own" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, completedRunWhereAddsEndedWith("TestSucceeded")*)
        run.addFailure("the event log could not be read")
        run.end()
        consolidation.module(core).end()
        val module = consolidation.state.coreTest
        (module.failed, module.outcome) shouldBe ((true, None))
      }
    }

    "given a failure" should {
      "not fail another module" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, api, "TestSucceeded")
        consolidation.module(api).end()
        consolidation.module(core).addFailure("the tests of core.test did not start")
        consolidation.state.moduleNamed(api).failed shouldBe false
      }
    }

    "given only output" should {
      "have no outcome once it and the consolidation have ended" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.add(stdout("loading samples.Noisy"))
        module.end()
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe None
      }
    }

    "it is recorded as having no tests matched" should {
      "not have failed" in {
        val consolidation = started()
        consolidation.module(core).noTestsMatched()
        consolidation.state.coreTest.failed shouldBe false
      }
    }

    "only the root has a failure attached" should {
      "have no outcome once it and the consolidation have ended" in {
        val consolidation = started()
        consolidation.module(core).end()
        consolidation.addFailure("the evaluation of the tests failed")
        consolidation.end()
        consolidation.state.coreTest.outcome shouldBe None
      }
    }

    "a test in one of its runs failed" should {
      "have failed" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestFailed")
        consolidation.state.coreTest.failed shouldBe true
      }
      "be the only module that has failed" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestFailed")
        endedRunOfModuleWhereAddsEndedWith(consolidation, api, "TestSucceeded")
        failedModuleNames(consolidation.state) shouldBe Vector(core)
      }
    }

    "every test in its runs succeeded" should {
      "not have failed" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestSucceeded")
        consolidation.state.coreTest.failed shouldBe false
      }
    }

    "one of its runs aborted" should {
      "have failed" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, """run: RunAborted(message: "out of memory")""").end()
        consolidation.state.coreTest.failed shouldBe true
      }
    }

    "it has no run" should {
      "have no test result, though another module has one" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, api, "TestSucceeded")
        consolidation.module(core)
        val state = consolidation.state
        (state.moduleNamed(api).hasTestResult, state.coreTest.hasTestResult) shouldBe ((true, false))
      }
    }

    "none of its runs reported a test result" should {
      "have no test result" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, runCompletes).end()
        runOfCoreGiven(consolidation, onlyAScopeRuns*).end()
        consolidation.state.coreTest.hasTestResult shouldBe false
      }
    }

    "a run that reported no suite is added before a run that reported a test result" should {
      "have a test result" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, runCompletes).end()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestSucceeded")
        consolidation.state.coreTest.hasTestResult shouldBe true
      }
    }

    "a run that reported no suite is added after a run that reported a test result" should {
      "have a test result" in {
        val consolidation = started()
        endedRunOfModuleWhereAddsEndedWith(consolidation, core, "TestSucceeded")
        runOfCoreGiven(consolidation, runCompletes).end()
        consolidation.state.coreTest.hasTestResult shouldBe true
      }
    }
  }
}
