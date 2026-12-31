package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

/**
 * Runs, in one test JVM, the suites that test `ConsolidatedTest` module definitions that do not compile. One build then
 * holds all these definitions, and they are compiled together once.
 */
final class SuitesSharingTheNonCompilingBuildSpec extends Suite with should.Matchers with SharedFixtureBuilds with NonCompilingConsolidatedTestBuilds {

  private val nonCompilingBuild: SharedFixtureBuild = sharedFixtureBuild(FixtureName.consolidatedTest, WorkspaceReset.onlyTheBuildFile)(_ => ())

  private lazy val compileOfNonCompilingDefinitions: CompileOfNonCompilingDefinitions = nonCompilingBuild.use(compileWithEveryNonCompilingDefinition)

  override val nestedSuites: IndexedSeq[Suite] =
    Vector(new ConsolidatedTestSpec(compileOfNonCompilingDefinitions), new ConsolidatedTestModulesThatDoNotCompileSpec(compileOfNonCompilingDefinitions))
}
