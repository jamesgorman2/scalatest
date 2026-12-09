package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

/**
 * Runs, in one test JVM, the suites whose tests check that a refused test command shortcut definition fails to
 * compile, so that one build holds every refused definition and compiles once.
 */
final class SuitesSharingTheRefusalBuildSpec extends Suite with should.Matchers with SharedFixtureBuilds with RefusedShortcutBuilds {

  private val refusalBuild: SharedFixtureBuild = sharedFixtureBuild(FixtureName.testCommandShortcut, WorkspaceReset.onlyTheBuildFile)(_ => ())

  private lazy val refusedShortcutsCompile: RefusedShortcutsCompile = refusalBuild.use(compileWithEveryRefusedDefinition)

  override val nestedSuites: IndexedSeq[Suite] =
    Vector(new TestCommandShortcutSpec(refusedShortcutsCompile), new TestCommandShortcutsThatDoNotCompileSpec(refusedShortcutsCompile))
}
