package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

/**
 * Runs the suites that check refused `ConsolidatedTest` module definitions in one test JVM. One build then holds every
 * refused definition and compiles once.
 */
final class SuitesSharingTheRefusalBuildSpec extends Suite with should.Matchers with SharedFixtureBuilds with RefusedConsolidatedTestBuilds {

  private val refusalBuild: SharedFixtureBuild = sharedFixtureBuild(FixtureName.consolidatedTest, WorkspaceReset.onlyTheBuildFile)(_ => ())

  private lazy val refusedConsolidatedTestsCompile: RefusedConsolidatedTestsCompile = refusalBuild.use(compileWithEveryRefusedDefinition)

  override val nestedSuites: IndexedSeq[Suite] =
    Vector(new ConsolidatedTestSpec(refusedConsolidatedTestsCompile), new ConsolidatedTestModulesThatDoNotCompileSpec(refusedConsolidatedTestsCompile))
}
