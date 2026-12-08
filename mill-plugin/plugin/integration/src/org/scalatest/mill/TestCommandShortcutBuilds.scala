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

/** Where a test module trait comes in a test module's parents, relative to `TestCommandShortcut`. */
enum TestModuleTraitOrder {
  case BeforeTheShortcutTrait
  case AfterTheShortcutTrait
}

/** The traits that a test command shortcut's definition extends. */
opaque type ShortcutParents = String

object ShortcutParents {

  val onlyTheShortcutTrait: ShortcutParents = "org.scalatest.mill.TestCommandShortcut"

  def withSampleTests(order: TestModuleTraitOrder): ShortcutParents =
    order match {
      case TestModuleTraitOrder.BeforeTheShortcutTrait => s"SampleTests, $onlyTheShortcutTrait"
      case TestModuleTraitOrder.AfterTheShortcutTrait => s"$onlyTheShortcutTrait, SampleTests"
    }

  extension (parents: ShortcutParents) {
    def code: String = parents
  }
}

/** A member of a test command shortcut's definition, other than its arguments. */
opaque type ShortcutMember = String

object ShortcutMember {

  def childModule(name: ChildName): ShortcutMember = s"object ${name.value} extends Module"

  def task(name: ChildName): ShortcutMember = s"""def ${name.value}: T[String] = Task { "" }"""

  def commandWithoutParameters(name: ChildName): ShortcutMember = s"""def ${name.value}(): Task.Command[String] = Task.Command { "" }"""

  def commandTakingAParameter(name: ChildName): ShortcutMember =
    s"def ${name.value}(suffix: String): Task.Command[String] = Task.Command { suffix }"

  extension (member: ShortcutMember) {
    def code: String = member
  }
}

final class TestCommandShortcutDefinition private (build: FixtureBuild, shortcut: ShortcutName) {

  def add(argument: OutputArgument): Unit =
    build.editBuild { text =>
      val start = text.indexOf(TestCommandShortcutDefinition.opening(shortcut, ShortcutParents.onlyTheShortcutTrait))
      require(start >= 0, s"the build file holds no test command shortcut ${shortcut.value}:\n$text")
      val endOfArguments = text.indexOf(TestCommandShortcutDefinition.closing, start)
      text.patch(endOfArguments, argument.code, 0)
    }
}

object TestCommandShortcutDefinition {

  private def opening(shortcut: ShortcutName, parents: ShortcutParents): String = s"object ${shortcut.value} extends ${parents.code} {"

  private val closing: String = "\n}"

  // The arguments come last, so that `add`, which inserts its code before the closing brace, extends them.
  def code(shortcut: ShortcutName, parents: ShortcutParents, members: Seq[ShortcutMember], argumentsCode: String): String =
    (Seq(opening(shortcut, parents), "  import org.scalatest.mill.Scalatest.Consolidation", "") ++
      members.flatMap(member => Seq(s"  ${member.code}", "")) ++
      Seq(s"  def arguments: Consolidation.Arguments = $argumentsCode")).mkString("\n") + closing

  def appendTo(build: FixtureBuild, shortcut: ShortcutName, argumentsCode: String, members: ShortcutMember*): TestCommandShortcutDefinition = {
    build.appendToBuild(code(shortcut, ShortcutParents.onlyTheShortcutTrait, members, argumentsCode))
    new TestCommandShortcutDefinition(build, shortcut)
  }
}

trait TestCommandShortcutBuilds extends FixtureBuilds { this: should.Matchers =>

  protected val integrationTests: ShortcutName = ShortcutName("integrationTests")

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

  protected val argumentsSelectingCoreIt: String = "Consolidation.select(core.it)"

  protected def defineShortcutWith(build: FixtureBuild, shortcut: ShortcutName, member: ShortcutMember): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsSelectingCoreIt, member)

  // Mill prints the run command's signature only after the build compiles and the shortcut resolves to the run command,
  // so matching it checks both.
  protected def shouldRefuseTheFurtherArgument(result: MillCommandResult, argument: String): Unit =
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
