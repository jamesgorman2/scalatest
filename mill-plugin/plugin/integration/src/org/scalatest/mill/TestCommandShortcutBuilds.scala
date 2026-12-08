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

/** The name of a child module or task of a module. */
opaque type ChildName = String

object ChildName {

  def apply(name: String): ChildName = name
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

  def childModule(name: ChildName): ShortcutMember = s"object $name extends Module"

  def task(name: ChildName): ShortcutMember = s"""def $name: T[String] = Task { "" }"""

  extension (member: ShortcutMember) {
    def code: String = member
  }
}

final class TestCommandShortcutDefinition private (build: FixtureBuild, shortcut: ShortcutName) {

  def addOutputArgument(argument: OutputArgument): Unit =
    build.editBuild { text =>
      val start = text.indexOf(TestCommandShortcutDefinition.opening(shortcut, ShortcutParents.onlyTheShortcutTrait))
      require(start >= 0, s"the build file holds no test command shortcut $shortcut:\n$text")
      val endOfArguments = text.indexOf(TestCommandShortcutDefinition.closing, start)
      text.patch(endOfArguments, argument.code, 0)
    }
}

object TestCommandShortcutDefinition {

  private def opening(shortcut: ShortcutName, parents: ShortcutParents): String = s"object $shortcut extends ${parents.code} {"

  private val closing: String = "\n}"

  // The arguments come last, so that an output argument added later goes at the end of the definition.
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

  private val argumentsSelectingCoreIt: String = "Consolidation.select(core.it)"

  protected def defineShortcutWithChildModule(build: FixtureBuild, shortcut: ShortcutName, child: ChildName): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsSelectingCoreIt, ShortcutMember.childModule(child))

  protected def defineShortcutWithTask(build: FixtureBuild, shortcut: ShortcutName, task: ChildName): Unit =
    TestCommandShortcutDefinition.appendTo(build, shortcut, argumentsSelectingCoreIt, ShortcutMember.task(task))

  protected def defineTestModuleThatIsAShortcut(build: FixtureBuild, shortcut: ShortcutName, order: TestModuleTraitOrder): Unit =
    defineShortcutInAScalaModule(build, shortcut, ShortcutParents.withSampleTests(order))

  // The fixture's test module trait `SampleTests` belongs to `SampleModule`, so only a child of a module extending
  // `SampleModule` can mix it in.
  private def defineShortcutInAScalaModule(build: FixtureBuild, shortcut: ShortcutName, parents: ShortcutParents): Unit =
    build.appendToBuild(
      Seq(
        "object reporting extends SampleModule {",
        indented(1)(TestCommandShortcutDefinition.code(shortcut, parents, Nil, argumentsSelectingCoreIt)),
        "}"
      ).mkString("\n")
    )

  // Each refused definition is one of these with a reserved name in place of its child's name, or with a test module
  // trait added, so a build holding it fails to compile only because of that change. The build file is left as it was.
  protected def requireShortcutsLikeTheRefusedOnesCompile(build: FixtureBuild): Unit = {
    val unchanged = build.buildText
    defineShortcutWithChildModule(build, ShortcutName("withChildModule"), ChildName("reports"))
    defineShortcutWithTask(build, ShortcutName("withTask"), ChildName("summary"))
    defineShortcutInAScalaModule(build, ShortcutName("withoutTestModuleTrait"), ShortcutParents.onlyTheShortcutTrait)
    build.compile()
    build.editBuild(_ => unchanged)
  }

  // Mill's report that the build's own `compile` task failed, not the compiler's message.
  protected def shouldFailToCompile(result: TestCommandResult): Unit =
    withClue(result.debugString) {
      result.succeeded shouldBe false
      result.consoleText should include("[error] compile Compilation failed")
    }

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
