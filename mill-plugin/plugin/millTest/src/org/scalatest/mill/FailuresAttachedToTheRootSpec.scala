package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FailuresAttachedToTheRootSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with GherkinKeywords
    with should.Matchers
    with BuildSteps
    with ScalatestCommandInvocationSteps
    with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  // Mill's evaluation throws only where a task throws a fatal error.
  private def anException: Throwable = new OutOfMemoryError("evaluator lost")

  private def givenTheCoreTestBackground(world: ScalatestCommandWorld): Unit =
    theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "core.test")

  private def millsTestDiscoveryThrowsFor(keyword: String => Unit, world: ScalatestCommandWorld, module: String, message: String): Unit = {
    keyword(s"Mill's test discovery for `$module` throws an exception with the message `$message`")
    world.build.changeTestModule(module)(_.copy(discoveryFailure = Some(message)))
  }

  private def moduleShouldHaveAFailureAttachedThatSaysTheRootsFailureStoppedItsTests(keyword: String => Unit, json: JsonOutputRoot, module: String): Unit = {
    keyword(s"`$module` should have a failure attached that says its tests did not run, because of a failure attached to the root")
    json.moduleNode(ModuleName(module)).failureMessages shouldBe Seq("the tests did not run, because of a failure attached to the root")
  }

  Feature("Failures attached to the root") {
    Rule("A root failure is attached to the root") {
      Scenario("The exception that Mill's evaluation throws is attached to the root") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          priyaIsRunningScalatestTestOn(And, world, "core.test")

          whenMillsEvaluationThrows(world, report, "an exception with the message `evaluator lost`", anException)

          theRootShouldHaveAFailureAttachedThatShows(Then, world.files.jsonRoot(report), "evaluator lost")
        }
      }
    }

    Rule("After a root failure, each test of a module whose tests started has an outcome") {
      Scenario("A test that ended before a root failure has its outcome") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          hasTheTestWhichSucceeds(And, world, "core.test", "pushes")
          theBuildHasTheJvmTestModules(And, world.addJvmTestModules, "api.test")
          priyaIsRunningScalatestTestOn(And, world, "core.test", "api.test")
          theTestsOfTheModuleHaveEnded(And, world, "core.test")

          whenMillsEvaluationThrows(world, report, "an exception", anException)

          theTestShouldHaveTheOutcome(Then, world.files.jsonRoot(report), "pushes", "succeeded")
        }
      }
    }

    Rule("After a root failure, each module has its own failure attached where scalatest/test can read it") {
      Scenario("A module whose dependencies failed to resolve has that failure attached after a root failure") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          theBuildHasTheJvmTestModules(And, world.addJvmTestModules, "api.test")
          failsToResolveItsDependencies(And, world, "api.test")
          priyaIsRunningScalatestTestOn(And, world, "core.test", "api.test")

          whenMillsEvaluationThrows(world, report, "an exception", anException)

          moduleShouldHaveAFailureAttachedThatShows(Then, world.files.jsonRoot(report), "api.test", "the error of resolving its dependencies", unresolvedDependency)
        }
      }

      Scenario("A module whose test discovery throws has that failure attached after a root failure") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          theBuildHasTheJvmTestModules(And, world.addJvmTestModules, "api.test")
          millsTestDiscoveryThrowsFor(And, world, "core.test", "discovery broke")
          priyaIsRunningScalatestTestOn(And, world, "core.test", "api.test")
          theTestsOfTheModuleHaveNotStarted(And, world, "api.test")

          whenMillsEvaluationThrows(world, report, "an exception", anException)

          moduleShouldHaveAFailureAttachedThatShows(Then, world.files.jsonRoot(report), "core.test", "`discovery broke`", "discovery broke")
        }
      }
    }

    Rule("After a root failure, a module has a failure saying that its tests did not run only when its tests never started and it has no failure of its own attached") {
      Scenario("A module whose tests have not started at a root failure has a failure saying they did not run") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          theBuildHasTheJvmTestModules(And, world.addJvmTestModules, "api.test")
          priyaIsRunningScalatestTestOn(And, world, "core.test", "api.test")
          theTestsOfTheModuleHaveNotStarted(And, world, "api.test")

          whenMillsEvaluationThrows(world, report, "an exception", anException)

          moduleShouldHaveAFailureAttachedThatSaysTheRootsFailureStoppedItsTests(Then, world.files.jsonRoot(report), "api.test")
        }
      }

      Scenario("A module whose tests ended before a root failure has no failure saying they did not run") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          theBuildHasTheJvmTestModules(And, world.addJvmTestModules, "api.test")
          priyaIsRunningScalatestTestOn(And, world, "core.test", "api.test")
          theTestsOfTheModuleHaveEnded(And, world, "core.test")

          whenMillsEvaluationThrows(world, report, "an exception", anException)

          moduleShouldHaveNoFailureAttachedThatSaysItsTestsDidNotRun(Then, world.files.jsonRoot(report), "core.test")
        }
      }

      Scenario("A module whose dependencies failed to resolve has no failure saying its tests did not run") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          theBuildHasTheJvmTestModules(And, world.addJvmTestModules, "api.test")
          failsToResolveItsDependencies(And, world, "api.test")
          priyaIsRunningScalatestTestOn(And, world, "core.test", "api.test")

          whenMillsEvaluationThrows(world, report, "an exception", anException)

          moduleShouldHaveNoFailureAttachedThatSaysItsTestsDidNotRun(Then, world.files.jsonRoot(report), "api.test")
        }
      }

      Scenario("A module that fails to compile has a failure saying its tests did not run when Mill's evaluation throws") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          theBuildHasTheJvmTestModules(And, world.addJvmTestModules, "api.test")
          failsToCompile(And, world, "core.test")
          priyaIsRunningScalatestTestOn(And, world, "core.test", "api.test")

          whenMillsEvaluationThrows(world, report, "an exception", anException)

          moduleShouldHaveAFailureAttachedThatSaysTheRootsFailureStoppedItsTests(Then, world.files.jsonRoot(report), "core.test")
        }
      }
    }

    Rule("Mill's report that scalatest/test failed names the root only when a failure is attached to it") {
      Scenario("Mill's report of the failed evaluation of scalatest/test names the failed root") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          priyaIsRunningScalatestTestOn(And, world, "core.test")

          val run = whenMillsEvaluationThrows(world, report, "an exception", anException)

          millsReportShouldNameTheRootAsFailed(Then, run)
        }
      }

      Scenario("Mill's report of a failed module leaves out the root") {
        ScalatestCommandWorld.within { world =>
          givenTheCoreTestBackground(world)
          failsToCompile(And, world, "core.test")

          val run = whenPriyaRunsScalatestTestOn(world, report, "core.test")

          millsReportShouldNotNameTheRoot(Then, run)
        }
      }
    }
  }
}
