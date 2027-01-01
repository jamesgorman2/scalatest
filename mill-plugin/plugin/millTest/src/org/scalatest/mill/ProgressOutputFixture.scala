package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.TestClassName
import org.scalatest.mill.modules.dependencies.LibraryVersion
import org.scalatest.mill.modules.dependencies.ResolvedDependency
import org.scalatest.mill.output.ProgressOutput

/** The builds and steps of scenarios that follow progress output from one tick to the next. */
private[mill] trait ProgressOutputFixture { this: GivenWhenThen =>

  /** @param beforeEnd what happens before `InMemoryBuild.finish` runs everything that is left */
  protected final case class EvaluationWithoutTests(reason: String, modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil)(
      val beforeEnd: InMemoryBuild => Unit
  )

  protected val core: ModuleName = ModuleName("core.test")

  protected val app: ModuleName = ModuleName("app.test")

  protected val terseFilePath: os.SubPath = os.sub / "dots.txt"

  protected val noTestMatches: EvaluationWithoutTests =
    EvaluationWithoutTests(
      reason = "no test in any module matches",
      modules = Seq(moduleWithTests(core, testCount = 0), moduleWithTests(app, testCount = 0)),
      testArguments = Seq("--", "-n", "samples.Slow")
    ) { build =>
      build.runChecks()
      build.startFirstTestClass(core)
      advanceToNextTick(build)
    }

  protected val moduleCannotBeRun: EvaluationWithoutTests =
    EvaluationWithoutTests(
      reason = "a selected module cannot be run",
      modules = Seq(
        moduleWithTests(core, testCount = 1),
        moduleWithTests(app, testCount = 1)
          .copy(scalaTestDependency = ResolvedDependency.pluginScalaTestVersion.copy(version = LibraryVersion("3.2.19")))
      )
    )(beforeEnd = _ => ())

  protected def moduleWithTests(name: ModuleName, testCount: Int): InMemoryTestModule =
    moduleWithTestClasses(name, InMemoryTestClass.withNumberedTests(TestClassName("samples.LedgerSpec"), testCount))

  protected def moduleWithTestClasses(name: ModuleName, testClasses: InMemoryTestClass*): InMemoryTestModule =
    InMemoryTestModule(name, forkGroups = Seq(testClasses))

  protected def succeedNextTests(worker: InMemoryTestWorker, count: Int): Unit = (1 to count).foreach(_ => worker.succeed(worker.startNextTest()))

  protected def terseFileArguments(reporter: String): Seq[String] = Seq(s"-f${ reporter }t", terseFilePath.toString)

  protected def advanceToNextTick(build: InMemoryBuild): Unit = build.advance(ProgressOutput.shortestGap)

  /** Gives a build with the modules `core` and `app`. */
  protected def givenUnknownTestClasses(terminal: Terminal)(test: InMemoryBuild => Unit): Unit =
    InMemoryBuild.withinTerminal(terminal)(moduleWithTests(core, testCount = 1), moduleWithTests(app, testCount = 1)) { build =>
      // Nothing to do: a module's test classes become known only when the test runs the task of its tests.
      Given("the test classes of every selected module are unknown")
      test(build)
    }

  protected def startEvaluationWithoutTests(build: InMemoryBuild, evaluation: EvaluationWithoutTests, outputArguments: Seq[String]): Unit =
    build.startScalatestTest(Seq(core.value, app.value) ++ outputArguments ++ evaluation.testArguments*)

  protected def whenScalatestTestEndsWithoutTests(build: InMemoryBuild, evaluation: EvaluationWithoutTests): Unit = {
    When(s"`scalatest/test` ends because ${ evaluation.reason }")
    evaluation.beforeEnd(build)
    build.finish()
  }
}
