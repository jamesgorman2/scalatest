package org.scalatest.mill

/** Runs `scalatest/test`, halting on failure, on an in-memory build. */
private[mill] trait HaltingInMemoryBuild {

  /** The file of the JSON output. */
  protected val report: os.SubPath = os.sub / "report.json"

  /**
   * Check the modules, then hold the task that runs each one's tests.
   *
   * @param testArguments the `--` that the user types after the module selectors, and what follows it
   */
  protected def withHeldTestRunsOf[A](modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      build.startScalatestTest(modules.map(_.name.value) ++ Seq("--halt-on-failure", "-fJ", report.toString) ++ testArguments*)
      build.runChecks()
      test(build)
    }
}
