package org.scalatest.mill

private[mill] trait HaltOnFailureFixture {

  protected val jsonReport: os.SubPath = os.sub / "report.json"

  protected def withCheckedModules[A](modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil)(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      startAndRunChecks(build, modules, testArguments)
      test(build)
    }

  /** @param testArguments the `--` that comes after the module selectors, and the arguments after it */
  protected def startAndRunChecks(build: InMemoryBuild, modules: Seq[InMemoryTestModule], testArguments: Seq[String] = Nil): Unit = {
    build.startScalatestTest(modules.map(_.name.value) ++ Seq("--halt-on-failure", "-fJ", jsonReport.toString) ++ testArguments*)
    build.runChecks()
  }
}
