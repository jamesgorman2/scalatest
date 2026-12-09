package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailuresAttachedToTheRootSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with BuildSteps
    with TestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private def anException: Throwable = new IllegalStateException("evaluator lost")

  private def givenTheCoreTestBackground(world: TestCommandWorld = TestCommandWorld.withSuites()): TestCommandWorld = {
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "core.test")
    world
  }

  Feature("Failures attached to the root") {
    info("The root is the node of the consolidated output that stands for an evaluation of scalatest/test as a whole. The root contains the modules that the evaluation selected.")
    info("A root failure is an exception that scalatest/test captures while the consolidation is open and that cannot be attributed to a module, a run or a test. An example is the exception that Mill's evaluation of the selected modules' tests throws.")
    info("It is also a root failure when Mill's evaluation of the selected modules' tests returns while a module's tests are still running.")

    Rule("A root failure is attached to the root") {
      Scenario("The exception that Mill's evaluation throws is attached to the root") {
        val world = givenTheCoreTestBackground()
        val invocation = priyaIsRunningTheTestCommandOn(Given, world.invocationWritingTo(report), "core.test")

        whenMillsEvaluationThrows(invocation, "an exception with the message `evaluator lost`", new IllegalStateException("evaluator lost"))

        theRootShouldHaveAFailureAttachedThatShows(Then, world.outputFiles.jsonRoot(report), "evaluator lost")
      }

      Scenario("A fatal error that Mill's evaluation throws leaves no consolidated output") {
        val world = givenTheCoreTestBackground()
        val invocation = priyaIsRunningTheTestCommandOn(Given, world.invocationWritingTo(report), "core.test")

        intercept[OutOfMemoryError] {
          whenMillsEvaluationThrows(invocation, "an out-of-memory error", new OutOfMemoryError("Java heap space"))
        }

        theTestCommandShouldWriteNoConsolidatedOutput(Then, world, report)
      }
    }

    Rule("Where Mill's evaluation returns while a module's tests are still running, a failure naming that module is attached to the root") {
      Scenario("A module whose tests are still running when Mill's evaluation returns is named in the root's failure") {
        val world = givenTheCoreTestBackground()
        val invocation = priyaIsRunningTheTestCommandOn(Given, world.invocationWritingTo(report), "core.test")
        theTestsOfTheModuleAreRunning(And, invocation, "core.test")

        whenMillsEvaluationReturns(invocation)

        theRootShouldHaveAFailureAttachedThatNames(Then, world.outputFiles.jsonRoot(report), "core.test")
      }
    }

    Rule("After a root failure, each test of a module whose tests started has an outcome") {
      info("A test of a module whose tests started has an outcome whether the test ended before the root failure or was still running when the root failure occurred.")

      Scenario("A test still running at a root failure has an outcome") {
        val world = givenTheCoreTestBackground()
        hasTheTestWhichSucceeds(Given, world, "core.test", "pushes")
        val invocation = priyaIsRunningTheTestCommandOn(And, world.invocationWritingTo(report), "core.test")
        theTestIsRunning(And, invocation, "pushes")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        theTestShouldHaveTheOutcome(Then, world.outputFiles.jsonRoot(report), "pushes", "succeeded")
      }
    }

    Rule("A failure attached to a module after a root failure is kept") {
      Scenario("A failure of discovery after a root failure is attached to the module") {
        val world = givenTheCoreTestBackground()
        val invocation = priyaIsRunningTheTestCommandOn(Given, world.invocationWritingTo(report), "core.test")
        theTestsOfTheModuleAreRunning(And, invocation, "core.test")
        millsEvaluationHasThrown(And, invocation, anException)

        whenMillsTestDiscoveryThrows(invocation, "core.test", "discovery broke")

        moduleShouldHaveAFailureAttachedThatShows(Then, world.outputFiles.jsonRoot(report), "core.test", "`discovery broke`", "discovery broke")
      }
    }

    Rule("The root ends once the tests of every module whose tests started have ended") {
      Scenario("The root ends after a test that was still running at a root failure") {
        val world = givenTheCoreTestBackground()
        val invocation = priyaIsRunningTheTestCommandOn(Given, world.invocationWritingTo(report), "core.test")
        theTestOfTheModuleIsRunning(And, invocation, "pushes", "core.test")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        theRootsEndTimeShouldBeNoEarlierThanTheEndTimeOf(Then, world.outputFiles.jsonRoot(report), "pushes")
      }
    }

    Rule("No module's tests start after a root failure") {
      Scenario("A module whose tests have not started at a root failure runs none of them") {
        // This rule needs a module run entered once the root has a failure.
        val world = givenTheCoreTestBackground(TestCommandWorld.enteringNotStartedModulesAfterTheFailure())
        theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "api.test")
        val invocation = priyaIsRunningTheTestCommandOn(And, world.invocationWritingTo(report), "core.test", "api.test")
        theTestsOfTheModuleHaveNotStarted(And, invocation, "api.test")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        moduleShouldHaveNoRun(Then, world.outputFiles.jsonRoot(report), "api.test")
      }
    }

    Rule("After a root failure, each module has its own failure attached where scalatest/test can read it") {
      info("scalatest/test can always read the failure of resolving a module's dependencies.")

      Scenario("A module whose dependencies failed to resolve has that failure attached after a root failure") {
        val world = givenTheCoreTestBackground()
        theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "api.test")
        failsToResolveItsDependencies(And, world, "api.test")
        val invocation = priyaIsRunningTheTestCommandOn(And, world.invocationWritingTo(report), "core.test", "api.test")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        moduleShouldHaveAFailureAttachedThatShows(Then, world.outputFiles.jsonRoot(report), "api.test", "the error of resolving its dependencies", unresolvedDependency)
      }
    }

    Rule("A root failure while scalatest/test checks one module for its own failure does not stop scalatest/test attaching the other modules' failures") {
      Scenario("A module's compile failure is attached though checking another module for its own failure throws") {
        val world = givenTheCoreTestBackground()
        theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "api.test")
        failsToCompile(And, world, "core.test")
        val invocation = priyaIsRunningTheTestCommandOn(And, world.invocationWritingTo(report), "core.test", "api.test")

        // The build gives the selected modules in name order, so `scalatest/test` checks api.test before core.test.
        whenMillThrowsWhileTheTestCommandChecksAModuleForItsOwnFailure(invocation, "api.test")

        moduleShouldHaveAFailureAttachedThatShows(Then, world.outputFiles.jsonRoot(report), "core.test", "the error of compiling it", compileFailureOf("core.test"))
      }
    }

    Rule("After a root failure, a module has a failure saying that its tests did not run only when its tests never started and it has no failure of its own attached") {
      info("A root failure that occurs while scalatest/test attaches the modules' failures, once their tests have ended, gives no module a failure saying that its tests did not run.")

      Scenario("A module whose tests have not started at a root failure has a failure saying they did not run") {
        val world = givenTheCoreTestBackground()
        theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "api.test")
        val invocation = priyaIsRunningTheTestCommandOn(And, world.invocationWritingTo(report), "core.test", "api.test")
        theTestsOfTheModuleHaveNotStarted(And, invocation, "api.test")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        moduleShouldHaveAFailureAttachedThatSaysItsTestsDidNotRun(Then, world.outputFiles.jsonRoot(report), "api.test")
      }

      Scenario("A module whose tests ended before a root failure has no failure saying they did not run") {
        val world = givenTheCoreTestBackground()
        val invocation = priyaIsRunningTheTestCommandOn(Given, world.invocationWritingTo(report), "core.test")
        theTestsOfTheModuleHaveEnded(And, invocation, "core.test")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        moduleShouldHaveNoFailureAttachedThatSaysItsTestsDidNotRun(Then, world.outputFiles.jsonRoot(report), "core.test")
      }

      Scenario("A module whose dependencies failed to resolve has no failure saying its tests did not run") {
        val world = givenTheCoreTestBackground()
        theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "api.test")
        failsToResolveItsDependencies(And, world, "api.test")
        val invocation = priyaIsRunningTheTestCommandOn(And, world.invocationWritingTo(report), "core.test", "api.test")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        moduleShouldHaveNoFailureAttachedThatSaysItsTestsDidNotRun(Then, world.outputFiles.jsonRoot(report), "api.test")
      }

      Scenario("A module that fails to compile has a failure saying its tests did not run when Mill's evaluation throws") {
        val world = givenTheCoreTestBackground()
        failsToCompile(Given, world, "core.test")
        val invocation = priyaIsRunningTheTestCommandOn(And, world.invocationWritingTo(report), "core.test")

        whenMillsEvaluationThrows(invocation, "an exception", anException)

        moduleShouldHaveAFailureAttachedThatSaysItsTestsDidNotRun(Then, world.outputFiles.jsonRoot(report), "core.test")
      }
    }

    Rule("Mill's report that scalatest/test failed names the root only when a failure is attached to it") {
      info("Where every `-fH` and `-fJ` file is written, Mill's report names the root whenever a failure is attached to the root.")
      info("Where an `-fH` or `-fJ` file cannot be written, Mill's report names each file that cannot be written, and does not name the root.")

      Scenario("Mill's report of the failed evaluation of scalatest/test names the failed root") {
        val world = givenTheCoreTestBackground()
        val invocation = priyaIsRunningTheTestCommandOn(Given, world.invocationWritingTo(report), "core.test")

        val result = whenMillsEvaluationThrows(invocation, "an exception", anException)

        millsReportShouldNameTheRootAsFailed(Then, result)
      }

      Scenario("Mill's report of a failed module leaves out the root") {
        val world = givenTheCoreTestBackground()
        failsToCompile(Given, world, "core.test")

        val result = whenPriyaRunsTheTestCommandOn(world, report, "core.test")

        millsReportShouldNotNameTheRoot(Then, result)
      }
    }
  }
}
