package org.scalatest.mill

private[mill] trait HaltOnFailureFixture {

  protected val jsonReport: os.SubPath = os.sub / "report.json"

  protected def withCheckedModules[A](modules: Seq[InMemoryTestModule])(test: InMemoryBuild => A): A =
    InMemoryBuild.within(modules*) { build =>
      startAndRunChecks(build, modules)
      test(build)
    }

  protected def startAndRunChecks(build: InMemoryBuild, modules: Seq[InMemoryTestModule]): Unit = {
    build.startScalatestTest(modules.map(_.name.value) ++ Seq("--halt-on-failure", "-fJ", jsonReport.toString)*)
    build.runChecks()
  }
}
