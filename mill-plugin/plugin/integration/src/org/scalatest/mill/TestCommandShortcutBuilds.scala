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

opaque type ShortcutName = String

object ShortcutName {

  def apply(name: String): ShortcutName = name

  extension (name: ShortcutName) {
    def value: String = name
  }
}

opaque type OutputArgument = String

object OutputArgument {

  def withoutPath(letter: OutputLetter): OutputArgument = s".f(Consolidation.${letter.character})"

  def to(letter: OutputLetter, file: os.SubPath): OutputArgument = s""".f(Consolidation.${letter.character}, "$file")"""

  extension (argument: OutputArgument) {
    def code: String = argument
  }
}

final class TestCommandShortcutDefinition private (build: FixtureBuild, shortcut: ShortcutName) {

  def addOutputArgument(argument: OutputArgument): Unit =
    build.editBuild { text =>
      val start = text.indexOf(TestCommandShortcutDefinition.header(shortcut))
      require(start >= 0, s"the build file holds no test command shortcut $shortcut:\n$text")
      val endOfArguments = text.indexOf(TestCommandShortcutDefinition.footer, start)
      text.patch(endOfArguments, argument.code, 0)
    }
}

object TestCommandShortcutDefinition {

  private def header(shortcut: ShortcutName): String =
    Seq(
      s"object $shortcut extends org.scalatest.mill.TestCommandShortcut {",
      "  import org.scalatest.mill.Scalatest.Consolidation",
      "",
      "  def arguments: Consolidation.Arguments = "
    ).mkString("\n")

  private val footer: String = "\n}"

  def appendTo(build: FixtureBuild, shortcut: ShortcutName, argumentsCode: String): TestCommandShortcutDefinition = {
    build.appendToBuild(header(shortcut) + argumentsCode + footer)
    new TestCommandShortcutDefinition(build, shortcut)
  }
}

trait TestCommandShortcutBuilds extends FixtureBuilds { this: should.Matchers =>

  protected def defineShortcut(
      build: FixtureBuild,
      shortcut: ShortcutName,
      firstModule: ModuleReference,
      otherModules: ModuleReference*
  ): TestCommandShortcutDefinition =
    TestCommandShortcutDefinition.appendTo(
      build,
      shortcut,
      s"Consolidation.select(${(firstModule +: otherModules).map(_.code).mkString(", ")})"
    )

  protected def defineShortcutWithArgumentsCode(build: FixtureBuild, shortcut: ShortcutName, argumentsCode: String): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsCode)

  // Mill prints the run command's signature only after the build compiles and the shortcut resolves to the run command,
  // so matching it checks both.
  protected def shouldRefuseTheFurtherArgument(result: TestCommandResult, argument: String): Unit =
    withClue(result.debugString) {
      result.consoleText should (include(s"Unknown argument: \"$argument\"") and include("Expected Signature:"))
    }

  // The test command writes each worker's event log in the module folder, which is named after the module.
  protected def moduleFoldersOf(build: FixtureBuild, module: ModuleName): Set[os.SubPath] =
    build.eventLogFiles.flatMap(eventLog => moduleFolderOf(module, eventLog.subRelativeTo(build.workspace))).toSet

  private def moduleFolderOf(module: ModuleName, eventLog: os.SubPath): Option[os.SubPath] =
    eventLog.segments.indexOf(module.value) match {
      case -1 => None
      case index => Some(os.sub / eventLog.segments.take(index + 1))
    }
}
