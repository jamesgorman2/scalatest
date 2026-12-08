package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutsThatDoNotCompileSpec
    extends AnyFreeSpec
    with should.Matchers
    with RefusedShortcutBuilds {

  "A build fails to compile where" - {
    "a test command shortcut has a task named consolidated" in {
      refusalBuild.use { build =>
        defineShortcutWithTask(build, integrationTests, ChildName("consolidated"))

        shouldFailToCompile(build.tryCompile())
      }
    }

    "a test command shortcut has a command with a parameter named consolidated" in {
      refusalBuild.use { build =>
        defineShortcutWithCommand(build, integrationTests, ChildName("consolidated"))

        shouldFailToCompile(build.tryCompile())
      }
    }

    "a test command shortcut has a command with a parameter named modules" in {
      refusalBuild.use { build =>
        defineShortcutWithCommand(build, integrationTests, ChildName("modules"))

        shouldFailToCompile(build.tryCompile())
      }
    }

    "a test command shortcut mixes in a trait with a command with a parameter named consolidated" in {
      refusalBuild.use { build =>
        defineShortcutMixingInATraitWithCommand(build, integrationTests, ChildName("consolidated"))

        shouldFailToCompile(build.tryCompile())
      }
    }

    "a test command shortcut mixes in a test module trait after TestCommandShortcut" in {
      refusalBuild.use { build =>
        defineTestModuleThatIsAShortcut(build, integrationTests, TestModuleTraitOrder.AfterTheShortcutTrait)

        shouldFailToCompile(build.tryCompile())
      }
    }
  }
}
