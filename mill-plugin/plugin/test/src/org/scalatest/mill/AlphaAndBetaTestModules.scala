package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

private[mill] final class AlphaAndBetaTestModules(forkGroupCountOfBetaTest: Int = 1) {

  private val createdMarkers = mutable.Buffer.empty[String]

  private val modules = new SampleJvmModules

  private val beta1: SampleSuite = markingSuite("Beta1")

  modules.add(ModuleName("alpha.test"), Seq(markingSuite("Alpha1"), markingSuite("Alpha2")))
  modules.addInForkGroups(ModuleName("beta.test"), Seq.fill(forkGroupCountOfBetaTest)(Seq(beta1)))

  val outputFiles: WorkspaceOutputFiles = modules.outputFiles

  val testCommand: TestCommandUnderTest = modules.testCommand

  def markers: Seq[String] = synchronized(createdMarkers.toSeq.sorted)

  def launcherOf(module: ModuleName): SampleWorkerLauncher = modules.launcherOf(module)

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
