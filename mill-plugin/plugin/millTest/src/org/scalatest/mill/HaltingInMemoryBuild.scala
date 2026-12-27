package org.scalatest.mill

/** Runs `scalatest/test`, halting on failure, on an in-memory build. */
private[mill] trait HaltingInMemoryBuild {

  /** The file of the JSON output. */
  protected val report: os.SubPath = os.sub / "report.json"

  /**
   * Give the test a build of the modules, in which `startAndHoldTestRuns` has been called on all of them.
   *
   * @param testArguments as in `startAndHoldTestRuns`
   */
  protected def withHeldTestRunsOf[A](modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      startAndHoldTestRuns(build, modules, testArguments)
      test(build)
    }

  /**
   * Start `scalatest/test` on the modules and check them, then hold the task that runs each one's tests.
   *
   * @param testArguments the `--` that the user types after the module selectors, and what follows it
   */
  protected def startAndHoldTestRuns(build: InMemoryBuild, modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil): Unit = {
    build.startScalatestTest(modules.map(_.name.value) ++ Seq("--halt-on-failure", "-fJ", report.toString) ++ testArguments*)
    build.runChecks()
  }
}
