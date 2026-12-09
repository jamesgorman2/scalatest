package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.ConsolidatedTest

@ConsolidatedTest
final class ConsolidatedTestCrossModuleSpec extends AnyFreeSpec with should.Matchers with SharedFixtureBuilds with ConsolidatedTestBuilds {

  private val crossTests: ConsolidatedTestName = ConsolidatedTestName("crossTests")

  private val crossModule: String =
    Seq(
      "object foo extends Cross[FooModule](\"3.3.8\")",
      "",
      "trait FooModule extends SampleModule, Cross.Module[String] {",
      "  object test extends SampleTests",
      "}"
    ).mkString("\n")

  private val crossConsolidatedTest: String =
    Seq(
      "object crossConsolidatedTest extends Cross[CrossConsolidatedTest](\"a\")",
      "",
      "trait CrossConsolidatedTest extends Cross.Module[String], org.scalatest.mill.ConsolidatedTest {",
      "  import org.scalatest.mill.Scalatest.Consolidation",
      "",
      "  def arguments: Consolidation.Arguments = Consolidation.select(core.it)",
      "}"
    ).mkString("\n")

  private val sharedBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.consolidatedTest, WorkspaceReset.onlyTheBuildFile) { build =>
      build.appendToBuild(crossModule)
      defineConsolidatedTestWithArgumentsCode(build, crossTests, "Consolidation.select(foo(\"3.3.8\").test)")
      build.appendToBuild(crossConsolidatedTest)
    }

  "A ConsolidatedTest module that selects a test module by its reference" - {
    "runs the test module of a cross module" in {
      sharedBuild.use { build =>
        val result = build.runMill(crossTests.value)

        shouldSucceed(result)
        withClue(result.debugString) {
          result.moduleLines should contain theSameElementsAs Seq("[foo.3_3_8.test]")
        }
      }
    }
  }

  "A ConsolidatedTest module that is a cross module" - {
    "runs the tests its arguments select" in {
      sharedBuild.use { build =>
        val result = build.runMill("crossConsolidatedTest[a]")

        shouldSucceed(result)
        withClue(result.debugString) {
          result.moduleLines should contain theSameElementsAs Seq("[core.it]")
        }
      }
    }
  }
}
