package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.StubTestCommandBuild.jvmModule

/** @param resolvingBuild the build the test command runs in, where it selects modules through module selection */
private[mill] final class TestCommandWorld(val build: StubTestCommandBuild, resolvingBuild: Option[ResolvingTestCommandBuild] = None) {

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  lazy val testCommand: TestCommandUnderTest = new TestCommandUnderTest(resolvingBuild.getOrElse(build), outputFiles.targetAt)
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

  /** A world whose test command selects among the build's modules through module selection, and runs each test module's suites. */
  def selectingAmong(modules: Seq[ResolvedModule[Unit]], suites: (String, Seq[SampleSuite])*): TestCommandWorld = {
    val build = new StubTestCommandBuild(Nil, suites = suites.map((module, moduleSuites) => ModuleName(module) -> moduleSuites).toMap)
    new TestCommandWorld(build, Some(new ResolvingTestCommandBuild(modules, build)))
  }
}
