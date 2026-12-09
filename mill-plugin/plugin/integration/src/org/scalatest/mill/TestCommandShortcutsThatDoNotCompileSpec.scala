package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutsThatDoNotCompileSpec(refusedShortcutsCompile: => RefusedShortcutsCompile)
    extends AnyFreeSpec
    with should.Matchers
    with RefusedShortcutBuilds {

  "A build fails to compile where" - {
    "a test command shortcut has a child module named modules" in {
      shouldBeRefused(refusedShortcutsCompile, RefusedShortcutDefinition.ChildModuleNamedModules)
    }

    "a test command shortcut has a task named consolidated" in {
      shouldBeRefused(refusedShortcutsCompile, RefusedShortcutDefinition.TaskNamedConsolidated)
    }

    "a test command shortcut mixes in a test module trait after TestCommandShortcut" in {
      shouldBeRefused(refusedShortcutsCompile, RefusedShortcutDefinition.TestModuleTraitAfterTheShortcutTrait)
    }
  }
}
