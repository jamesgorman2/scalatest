package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutCrossModuleSpec extends AnyFreeSpec with should.Matchers with TestCommandShortcutBuilds {

  private val crossTests: ShortcutName = ShortcutName("crossTests")

  private val crossModule: String =
    Seq(
      "object foo extends Cross[FooModule](\"3.3.8\")",
      "",
      "trait FooModule extends SampleModule, Cross.Module[String] {",
      "  object test extends SampleTests",
      "}"
    ).mkString("\n")

  "A test command shortcut that selects a test module by its reference" - {
    "runs the test module of a cross module" in {
      withFixtureBuild(FixtureName.testCommandShortcut) { build =>
        build.appendToBuild(crossModule)
        defineShortcutWithArgumentsCode(build, crossTests, "Consolidation.select(foo(\"3.3.8\").test)")

        val result = build.runMill(crossTests.value)

        shouldSucceed(result)
        withClue(result.debugString) {
          result.moduleLines should contain theSameElementsAs Seq("[foo.3_3_8.test]")
        }
      }
    }
  }

  "A test command shortcut that is a cross module" - {
    "runs the tests its arguments select" in {
      withFixtureBuild(FixtureName.testCommandShortcut) { build =>
        build.appendToBuild(
          Seq(
            "object crossShortcut extends Cross[CrossShortcut](\"a\")",
            "",
            "trait CrossShortcut extends Cross.Module[String], org.scalatest.mill.TestCommandShortcut {",
            "  import org.scalatest.mill.Scalatest.Consolidation",
            "",
            "  def arguments: Consolidation.Arguments = Consolidation.select(core.it)",
            "}"
          ).mkString("\n")
        )

        val result = build.runMill("crossShortcut[a]")

        shouldSucceed(result)
        withClue(result.debugString) {
          result.moduleLines should contain theSameElementsAs Seq("[core.it]")
        }
      }
    }
  }
}
