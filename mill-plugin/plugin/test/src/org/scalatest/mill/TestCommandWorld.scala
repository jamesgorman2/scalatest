package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.StubTestCommandBuild.jvmModule

private[mill] final class TestCommandWorld(val build: StubTestCommandBuild) {

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  lazy val testCommand: TestCommandUnderTest = new TestCommandUnderTest(build, outputFiles.targetAt)
}

private[mill] object TestCommandWorld {

  def withSuites(modules: (String, Seq[SampleSuite])*): TestCommandWorld =
    new TestCommandWorld(
      new StubTestCommandBuild(
        modules.map((module, _) => jvmModule(module)),
        suites = modules.map((module, suites) => ModuleName(module) -> suites).toMap,
        selection = StubTestCommandBuild.modulesTheSelectorsName
      )
    )
}
