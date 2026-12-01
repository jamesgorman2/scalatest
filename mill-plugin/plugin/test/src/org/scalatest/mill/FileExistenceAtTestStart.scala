package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/** Whether a file existed in the workspace each time a test started. */
private[mill] final class FileExistenceAtTestStart private (outputFiles: WorkspaceOutputFiles, file: String) {

  private val existedAtEachStart = mutable.Buffer.empty[Boolean]

  def eachStart: Seq[Boolean] = existedAtEachStart.toSeq

  private def recordingTest(name: String): SampleTest =
    SampleTest.running(name) {
      existedAtEachStart += outputFiles.exists(file)
      None
    }
}

private[mill] object FileExistenceAtTestStart {

  /** Records, each time core.test's StackSuite's test pushes starts, whether the file exists. */
  def recordedByPushes(world: TestCommandWorld, file: String): FileExistenceAtTestStart = {
    val existence = new FileExistenceAtTestStart(world.outputFiles, file)
    world.changeBuild(_.withSuites(ModuleName("core.test"), Seq(SampleSuite.stackSuite.withTest(existence.recordingTest("pushes")))))
    existence
  }
}
