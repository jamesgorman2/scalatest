package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.StubTestCommandBuild.jvmModule
import scala.collection.mutable

private[mill] final class TestCommandWorld private (
    stubBuildRunning: Seq[(ModuleName, Seq[SampleSuite])] => StubTestCommandBuild,
    moduleSelection: Option[(StubTestCommandBuild, Seq[ResolvedModule[Unit]]) => TestCommandBuild[Unit]]
) {

  private val modulesOfTheBuild = mutable.Buffer.empty[ResolvedModule[Unit]]
  private val suitesOfTheBuild = mutable.Buffer.empty[(ModuleName, Seq[SampleSuite])]
  private var changesToTheBuild: StubTestCommandBuild => StubTestCommandBuild = identity
  private var buildMade = false

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  val moduleFolders: InMemoryModuleFolders = new InMemoryModuleFolders

  lazy val build: StubTestCommandBuild = {
    buildMade = true
    changesToTheBuild(stubBuildRunning(suitesOfTheBuild.toSeq))
  }

  lazy val testCommand: TestCommandUnderTest = {
    val selectingBuild = moduleSelection.fold(build)(selectingAmong => selectingAmong(build, modulesOfTheBuild.toSeq))
    new TestCommandUnderTest(moduleFolders.readByEachRun(selectingBuild), outputFiles.targetAt, moduleFolders.cleared)
  }

  /** Adds modules for module selection to select among, which only a world made by `selectingAmong` takes, and suites. */
  def add(modulesToSelectAmong: Seq[ResolvedModule[Unit]], suites: (String, Seq[SampleSuite])*): Unit = {
    requireTheBuildNotMade()
    require(
      modulesToSelectAmong.isEmpty || moduleSelection.isDefined,
      "a world made by withSuites selects among the modules of its suites, and takes no other modules"
    )
    modulesOfTheBuild ++= modulesToSelectAmong
    suitesOfTheBuild ++= suites.map((module, moduleSuites) => ModuleName(module) -> moduleSuites)
  }

  /** Changes the build by `change` when it is made. */
  def changeBuild(change: StubTestCommandBuild => StubTestCommandBuild): Unit = {
    requireTheBuildNotMade()
    changesToTheBuild = changesToTheBuild.andThen(change)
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
      None
    )
    world.add(Nil, modules*)
    world
  }

  def selectingAmong(modulesToSelectAmong: Seq[ResolvedModule[Unit]], suites: (String, Seq[SampleSuite])*): TestCommandWorld = {
    val world = new TestCommandWorld(
      suites => new StubTestCommandBuild(Nil, suites = suites.toMap),
      Some((build, modulesOfTheBuild) => new ResolvingTestCommandBuild(modulesOfTheBuild, build))
    )
    world.add(modulesToSelectAmong, suites*)
    world
  }
}
