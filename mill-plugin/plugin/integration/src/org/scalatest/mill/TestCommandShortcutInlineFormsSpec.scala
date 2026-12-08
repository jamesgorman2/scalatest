package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutInlineFormsSpec extends AnyFreeSpec with should.Matchers with TestCommandShortcutBuilds {

  private val crossTests: ShortcutName = ShortcutName("crossTests")

  private val crossModule: String =
    Seq(
      "object foo extends Cross[FooModule](\"3.3.8\")",
      "",
      "trait FooModule extends SampleModule, Cross.Module[String] {",
      "  object test extends SampleTests",
      "}"
    ).mkString("\n")

  "A test command shortcut that selects test modules by their references" - {
    "runs the cross module its first select names and each test module a later select adds" in {
      withFixtureBuild(FixtureName.testCommandShortcut) { build =>
        build.appendToBuild(crossModule)
        defineShortcutWithArgumentsCode(build, crossTests, "Consolidation.select(foo(\"3.3.8\").test).select(core.it, build.util.it)")

        val result = build.runMill(crossTests.value)

        shouldSucceed(result)
        withClue(result.debugString) {
          result.moduleLines should contain theSameElementsAs Seq("[foo.3_3_8.test]", "[core.it]", "[util.it]")
        }
      }
    }
  }
}
