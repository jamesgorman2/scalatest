package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutsThatDoNotCompileSpec
    extends AnyFreeSpec
    with should.Matchers
    with TestCommandShortcutBuilds
    with SharedFixtureBuilds {

  private val integrationTests: ShortcutName = ShortcutName("integrationTests")

  private val refusalBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.testCommandShortcut, WorkspaceReset.onlyTheBuildFile)(requireShortcutsLikeTheRefusedOnesCompile)

  "A build fails to compile where" - {
    "a test command shortcut has a task named consolidated" in {
      refusalBuild.use { build =>
        defineShortcutWithTask(build, integrationTests, ChildName("consolidated"))

        shouldFailToCompile(build.tryCompile())
      }
    }

    "a test module mixes in a test module trait after TestCommandShortcut" in {
      refusalBuild.use { build =>
        defineTestModuleThatIsAShortcut(build, integrationTests, TestModuleTraitOrder.AfterTheShortcutTrait)

        shouldFailToCompile(build.tryCompile())
      }
    }
  }
}
