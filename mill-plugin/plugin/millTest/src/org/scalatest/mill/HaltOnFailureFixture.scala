package org.scalatest.mill

/** Runs `scalatest/test --halt-on-failure` on an in-memory build. */
private[mill] trait HaltOnFailureFixture {

  protected val jsonReport: os.SubPath = os.sub / "report.json"

  /** Runs `test` on a build of the modules after [[startAndRunChecks]]. */
  protected def withCheckedModules[A](modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      startAndRunChecks(build, modules, testArguments)
      test(build)
    }

  /**
   * Starts `scalatest/test` on the modules and runs their checks. It does not start the modules' tests.
   *
   * @param testArguments the `--` that comes after the module selectors, and the arguments after it
   */
  protected def startAndRunChecks(build: InMemoryBuild, modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil): Unit = {
    build.startScalatestTest(modules.map(_.name.value) ++ Seq("--halt-on-failure", "-fJ", jsonReport.toString) ++ testArguments*)
    build.runChecks()
  }
}
