package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.Suite
import org.scalatest.matchers.Matcher
import org.scalatest.matchers.should

trait SeveralModulesFixture extends JsonOutputFixture with SharedFixtureBuilds with FixtureBuildSteps { this: Suite & should.Matchers & GivenWhenThen =>

  protected def givenTheBackground(): Unit

  private val severalModulesReset: WorkspaceReset = WorkspaceReset.emptyMarkersFolder.and(WorkspaceReset.noJsonOutputFile)

  protected def sharedSeveralModules(): SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.severalModules, severalModulesReset)(_ => ())

  protected def sharedSeveralModulesRestoringFixtureFiles(paths: os.SubPath*): SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.severalModules, severalModulesReset.and(WorkspaceReset.fixtureFiles(paths*)))(_ => ())

  protected def inSharedBuild[A](sharedBuild: SharedFixtureBuild)(test: FixtureBuild => A): A = {
    givenTheBackground()
    sharedBuild.use(test)
  }

  protected def addToTestModule(build: FixtureBuild, module: String, members: String*): Unit =
    build.replaceInBuild(moduleWithEmptyTestModule(module), moduleWithTestModuleHolding(module, members*))

  protected def replaceInSuite(build: FixtureBuild, module: String, suite: String)(from: String, to: String): Unit =
    build.replaceInSource(build.samplesOf(module) / s"$suite.scala", from, to)

  protected def runScalatestTestWithTwoJobsParsingJsonOutput(build: FixtureBuild)(selectors: String*): (MillCommandResult, JsonNode) =
    build.resultAndJsonOutput(runScalatestTestWithTwoJobsWritingJsonOutput(build)(selectors*))

  protected def moduleNode(json: JsonNode, module: String): JsonNode = json.node(NodeKind.Module, module)

  protected def runNodesOf(json: JsonNode, module: String): Seq[JsonNode] = moduleNode(json, module).nodes.filter(_.kind == NodeKind.Run)

  protected def moduleNodeNames(json: JsonNode): Seq[String] = json.contents.map(_.name)

  protected def shouldHaveOneFailure(json: JsonNode, module: String): Unit =
    moduleNode(json, module).failureMessages should have size 1

  protected def shouldHaveOneFailure(json: JsonNode, module: String, messageMatcher: Matcher[String]): Unit = {
    shouldHaveOneFailure(json, module)
    moduleNode(json, module).failureMessages.head should messageMatcher
  }
}
