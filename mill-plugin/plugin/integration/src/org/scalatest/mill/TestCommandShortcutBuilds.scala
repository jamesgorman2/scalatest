package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

opaque type ModuleReference = String

object ModuleReference {

  def apply(code: String): ModuleReference = code

  extension (reference: ModuleReference) {
    def code: String = reference
  }
}

final class TestCommandShortcutDefinition private (build: FixtureBuild, shortcut: String, argumentsCode: String) {

  private def code: String =
    Seq(
      s"object $shortcut extends org.scalatest.mill.TestCommandShortcut {",
      "  import org.scalatest.mill.Scalatest.Consolidation",
      "",
      s"  def arguments: Consolidation.Arguments = $argumentsCode",
      "}"
    ).mkString("\n")

  def addOutputArgumentWithoutPath(letters: String): TestCommandShortcutDefinition = {
    val changed = new TestCommandShortcutDefinition(build, shortcut, s"$argumentsCode.f(Consolidation.$letters)")
    build.replaceInBuild(code, changed.code)
    changed
  }
}

object TestCommandShortcutDefinition {

  def appendTo(build: FixtureBuild, shortcut: String, argumentsCode: String): TestCommandShortcutDefinition = {
    val definition = new TestCommandShortcutDefinition(build, shortcut, argumentsCode)
    build.appendToBuild(definition.code)
    definition
  }
}

trait TestCommandShortcutBuilds extends FixtureBuilds { this: should.Matchers =>

  protected def defineShortcut(build: FixtureBuild, shortcut: String, argumentsCode: String): TestCommandShortcutDefinition =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsCode)

  // The test command writes each worker's event log in the module folder, which is named after the module.
  protected def moduleFoldersOf(build: FixtureBuild, module: ModuleName): Set[os.SubPath] =
    build.eventLogFiles.flatMap(eventLog => folderNamedAfter(module, eventLog.subRelativeTo(build.workspace))).toSet

  private def folderNamedAfter(module: ModuleName, eventLog: os.SubPath): Option[os.SubPath] =
    eventLog.segments.inits.find(_.lastOption.contains(module.value)).map(segments => os.sub / segments)
}
