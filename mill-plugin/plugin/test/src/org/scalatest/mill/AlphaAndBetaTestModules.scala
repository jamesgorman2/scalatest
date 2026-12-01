package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/** alpha.test and beta.test, holding the suites `SampleSuite.ofAlphaTestAndBetaTest` gives them, each run by a `JvmTestModuleRun`. */
private[mill] final class AlphaAndBetaTestModules(forkGroupCountOfBetaTest: Int = 1) {

  private val modules = new SampleJvmModules

  val testsRun: TestsRun = new TestsRun

  private val suitesOf: Map[String, Seq[SampleSuite]] =
    SampleSuite.ofAlphaTestAndBetaTest.map((module, suites) => module -> suites.map(_.recordingRunsIn(testsRun))).toMap

  modules.add(ModuleName("alpha.test"), suitesOf("alpha.test"))
  modules.addInForkGroups(ModuleName("beta.test"), Seq.fill(forkGroupCountOfBetaTest)(suitesOf("beta.test")))

  val outputFiles: WorkspaceOutputFiles = modules.outputFiles

  val testCommand: TestCommandUnderTest = modules.testCommand

  def launcherOf(module: ModuleName): SampleWorkerLauncher = modules.launcherOf(module)
}
