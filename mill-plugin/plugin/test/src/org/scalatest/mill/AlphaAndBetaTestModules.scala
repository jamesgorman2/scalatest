package org.scalatest.mill

import scala.collection.mutable

/**
 * The build of the JVM test modules alpha.test, holding the suites Alpha1 and Alpha2, and beta.test, holding Beta1,
 * each run as the test command runs it. Each suite's tests, fast and slow, succeed, and each, when it runs, creates its
 * marker, `<suite>.<test>`. Each of beta.test's fork groups holds only Beta1.
 */
private[mill] final class AlphaAndBetaTestModules(forkGroupsOfBetaTest: Int = 1) {

  private val createdMarkers = mutable.Buffer.empty[String]

  private val modules = new SampleJvmModules

  private val beta1: SampleSuite = markingSuite("Beta1")

  modules.add("alpha.test", Seq(markingSuite("Alpha1"), markingSuite("Alpha2")))
  modules.add("beta.test", Seq(beta1), Some(Seq.fill(forkGroupsOfBetaTest)(Seq(beta1))))

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  val testCommand: TestCommandUnderTest = new TestCommandUnderTest(modules.build, outputFiles.targetAt, now = () => modules.now())

  /** The markers created, sorted by name. */
  def markers: Seq[String] = synchronized(createdMarkers.toSeq.sorted)

  def launcherOf(module: String): SampleWorkerLauncher = modules.launcherOf(module)

  private def markingSuite(name: String): SampleSuite =
    SampleSuite(
      name,
      Seq("fast", "slow").map { test =>
        SampleTest.running(test) {
          synchronized(createdMarkers += s"$name.$test")
          None
        }
      }
    )
}
