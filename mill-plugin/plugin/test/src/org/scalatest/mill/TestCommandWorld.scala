package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.RecordingTestCommandBuild.jvmModule
import scala.collection.mutable

private[mill] final class TestCommandWorld private (
    buildRunning: Seq[(ModuleName, Seq[SampleSuite])] => RecordingTestCommandBuild,
    moduleSelection: Option[(RecordingTestCommandBuild, Seq[ResolvedModule[Unit]]) => TestCommandBuild[Unit]]
) {

  private val modulesOfTheBuild = mutable.Buffer.empty[ResolvedModule[Unit]]
  private val suitesOfTheBuild = mutable.Buffer.empty[(ModuleName, Seq[SampleSuite])]
  private var changesToTheBuild: RecordingTestCommandBuild => RecordingTestCommandBuild = identity
  private var changesToTheEvaluation: TestCommandBuild[Unit] => TestCommandBuild[Unit] = identity
  private var clock: () => Instant = () => Instant.EPOCH
  private var buildMade = false

  val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

  val moduleFolders: InMemoryModuleFolders = new InMemoryModuleFolders

  lazy val build: RecordingTestCommandBuild = {
    buildMade = true
    changesToTheBuild(buildRunning(suitesOfTheBuild.toSeq))
  }

  lazy val testCommand: TestCommandUnderTest = {
    val selectingBuild = moduleSelection.fold(build)(selectingAmong => selectingAmong(build, modulesOfTheBuild.toSeq))
    new TestCommandUnderTest(changesToTheEvaluation(selectingBuild), outputFiles.targetAt, moduleFolders.cleared, clock)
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
  def changeBuild(change: RecordingTestCommandBuild => RecordingTestCommandBuild): Unit = {
    requireTheBuildNotMade()
    changesToTheBuild = changesToTheBuild.andThen(change)
  }

  /** Applies `change` to the build once it is made, to change how it evaluates the selected modules' tests. */
  def changeEvaluation(change: TestCommandBuild[Unit] => TestCommandBuild[Unit]): Unit = {
    requireTheBuildNotMade()
    changesToTheEvaluation = changesToTheEvaluation.andThen(change)
  }

  /** Gives the test command `now` as its clock. */
  def changeClock(now: () => Instant): Unit = {
    requireTheBuildNotMade()
    clock = now
  }

  private def requireTheBuildNotMade(): Unit = require(!buildMade, "the build is fixed once the test command or its build is used")
}

private[mill] object TestCommandWorld {

  def withSuites(modules: (String, Seq[SampleSuite])*): TestCommandWorld = {
    val world = new TestCommandWorld(
      suites =>
        new RecordingTestCommandBuild(suites.map((module, _) => jvmModule(module.value)), suites = suites.toMap),
      None
    )
    world.add(Nil, modules*)
    world
  }

  def selectingAmong(modulesToSelectAmong: Seq[ResolvedModule[Unit]], suites: (String, Seq[SampleSuite])*): TestCommandWorld = {
    val world = new TestCommandWorld(
      suites => new RecordingTestCommandBuild(Nil, suites = suites.toMap),
      Some((build, modulesOfTheBuild) => new ResolvingTestCommandBuild(modulesOfTheBuild, build))
    )
    world.add(modulesToSelectAmong, suites*)
    world
  }
}
