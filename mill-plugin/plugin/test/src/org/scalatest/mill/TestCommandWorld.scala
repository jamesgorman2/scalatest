package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.StubTestCommandBuild.jvmModule
import scala.collection.mutable

private[mill] final class TestCommandWorld private (
    stubBuildRunning: Seq[(ModuleName, Seq[SampleSuite])] => StubTestCommandBuild,
    buildTheTestCommandRunsIn: (StubTestCommandBuild, Seq[ResolvedModule[Unit]]) => TestCommandBuild[Unit]
) {

  private val modulesOfTheBuild = mutable.Buffer.empty[ResolvedModule[Unit]]
  private val suitesOfTheBuild = mutable.Buffer.empty[(ModuleName, Seq[SampleSuite])]
  private var changesToTheBuild: StubTestCommandBuild => StubTestCommandBuild = identity
  private var buildMade = false

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  lazy val build: StubTestCommandBuild = {
    buildMade = true
    changesToTheBuild(stubBuildRunning(suitesOfTheBuild.toSeq))
  }

  lazy val testCommand: TestCommandUnderTest = new TestCommandUnderTest(buildTheTestCommandRunsIn(build, modulesOfTheBuild.toSeq), outputFiles.targetAt)

  def adding(modulesToSelectAmong: Seq[ResolvedModule[Unit]], suites: (String, Seq[SampleSuite])*): Unit = {
    requireTheBuildNotMade()
    modulesOfTheBuild ++= modulesToSelectAmong
    suitesOfTheBuild ++= suites.map((module, moduleSuites) => ModuleName(module) -> moduleSuites)
  }

  /** This world, whose build is changed by `change` when it is made, and whose workspace is as it is. */
  def withBuild(change: StubTestCommandBuild => StubTestCommandBuild): TestCommandWorld = {
    requireTheBuildNotMade()
    changesToTheBuild = changesToTheBuild.andThen(change)
    this
  }

  private def requireTheBuildNotMade(): Unit = require(!buildMade, "the build is fixed once the test command or its build is used")
}

private[mill] object TestCommandWorld {

  def withSuites(modules: (String, Seq[SampleSuite])*): TestCommandWorld = {
    val world = new TestCommandWorld(
      suites =>
        new StubTestCommandBuild(
          suites.map((module, _) => jvmModule(module.value)),
          suites = suites.toMap,
          selection = StubTestCommandBuild.modulesTheSelectorsName
        ),
      (build, _) => build
    )
    world.adding(Nil, modules*)
    world
  }

  def selectingAmong(modulesToSelectAmong: Seq[ResolvedModule[Unit]], suites: (String, Seq[SampleSuite])*): TestCommandWorld = {
    val world = new TestCommandWorld(
      suites => new StubTestCommandBuild(Nil, suites = suites.toMap),
      (build, modulesOfTheBuild) => new ResolvingTestCommandBuild(modulesOfTheBuild, build)
    )
    world.adding(modulesToSelectAmong, suites*)
    world
  }
}
