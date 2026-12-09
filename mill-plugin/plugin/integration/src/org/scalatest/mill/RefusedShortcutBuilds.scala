package org.scalatest.mill

import org.scalatest.matchers.should

import scala.util.matching.Regex

/**
 * A test command shortcut's definition that the plugin refuses, and its near-copy, which differs from it only in the
 * reserved name or the test module trait that the plugin refuses.
 */
final case class RefusedShortcutCode(refused: String, nearCopy: String)

object RefusedShortcutCode {

  private val argumentsSelectingCoreIt: String = "Consolidation.select(core.it)"

  def withAReservedName(
      shortcut: ShortcutName,
      member: ChildName => ShortcutMember,
      nearCopyName: ChildName,
      reservedName: ChildName
  ): RefusedShortcutCode = {
    def shortcutWith(memberName: ChildName): String =
      TestCommandShortcutDefinition.code(shortcut, ShortcutParents.onlyTheShortcutTrait, Seq(member(memberName)), argumentsSelectingCoreIt)
    RefusedShortcutCode(refused = shortcutWith(reservedName), nearCopy = shortcutWith(nearCopyName))
  }

  def ofATestModuleThatIsAShortcut(shortcut: ShortcutName, order: TestModuleTraitOrder): RefusedShortcutCode =
    RefusedShortcutCode(
      refused = shortcutInASampleModule(shortcut, ShortcutParents.withSampleTests(order)),
      nearCopy = shortcutInASampleModule(shortcut, ShortcutParents.onlyTheShortcutTrait)
    )

  // The fixture's test module trait `SampleTests` belongs to `SampleModule`, so only a child of a module extending
  // `SampleModule` can mix it in.
  private def shortcutInASampleModule(shortcut: ShortcutName, parents: ShortcutParents): String =
    Seq(
      s"object ${shortcut.value}Module extends SampleModule {",
      indented(1)(TestCommandShortcutDefinition.code(shortcut, parents, Nil, argumentsSelectingCoreIt)),
      "}"
    ).mkString("\n")
}

/** Each test command shortcut definition that the refusal build holds. */
enum RefusedShortcutDefinition(val code: RefusedShortcutCode) {

  case ChildModuleNamedModules
      extends RefusedShortcutDefinition(
        RefusedShortcutCode.withAReservedName(
          ShortcutName("childModuleNamedModules"),
          ShortcutMember.childModule,
          nearCopyName = ChildName("reports"),
          reservedName = ChildName("modules")
        )
      )

  case TaskNamedConsolidated
      extends RefusedShortcutDefinition(
        RefusedShortcutCode.withAReservedName(
          ShortcutName("taskNamedConsolidated"),
          ShortcutMember.task,
          nearCopyName = ChildName("summary"),
          reservedName = ChildName("consolidated")
        )
      )

  case CommandNamedConsolidatedWithoutParameters
      extends RefusedShortcutDefinition(
        RefusedShortcutCode.withAReservedName(
          ShortcutName("commandNamedConsolidated"),
          ShortcutMember.commandWithoutParameters,
          nearCopyName = ChildName("summarise"),
          reservedName = ChildName("consolidated")
        )
      )

  case TestModuleTraitBeforeTheShortcutTrait
      extends RefusedShortcutDefinition(
        RefusedShortcutCode.ofATestModuleThatIsAShortcut(ShortcutName("testModuleTraitFirst"), TestModuleTraitOrder.BeforeTheShortcutTrait)
      )

  case TestModuleTraitAfterTheShortcutTrait
      extends RefusedShortcutDefinition(
        RefusedShortcutCode.ofATestModuleThatIsAShortcut(ShortcutName("testModuleTraitLast"), TestModuleTraitOrder.AfterTheShortcutTrait)
      )
}

/** The one compile that every refusal test reads. */
final case class RefusedShortcutsCompile(result: MillCommandResult, linesOfEachDefinition: Map[RefusedShortcutDefinition, Range]) {

  def buildFileLinesWithAnError: Set[Int] =
    RefusedShortcutsCompile.errorPosition.findAllMatchIn(result.consoleText).map(_.group(1).toInt).toSet
}

object RefusedShortcutsCompile {

  // Matches the build file line and column that Mill gives for each compile error, not the compiler's message.
  private val errorPosition: Regex = """\[error\] build\.mill:(\d+):\d+""".r
}

trait RefusedShortcutBuilds extends TestCommandShortcutBuilds { this: should.Matchers =>

  // The compiler's override checks report every refused definition in one compile. Each near-copy keeps its refused
  // definition's names, which nothing else in the build uses, so the near-copies compiling shows that each refused
  // definition fails only because of its reserved name or its test module trait.
  protected def compileWithEveryRefusedDefinition(build: FixtureBuild): RefusedShortcutsCompile = {
    val definitions = RefusedShortcutDefinition.values.toSeq
    val unchanged = build.buildText
    definitions.foreach(definition => build.appendToBuild(definition.code.nearCopy))
    build.compile()
    build.editBuild(_ => unchanged)
    definitions.foreach(definition => build.appendToBuild(definition.code.refused))
    val buildText = build.buildText
    RefusedShortcutsCompile(build.tryCompile(), definitions.map(definition => definition -> linesOf(buildText, definition.code.refused)).toMap)
  }

  private def linesOf(buildText: String, code: String): Range = {
    val start = buildText.indexOf(code)
    require(start >= 0, s"the build file holds no definition\n$code\n:\n$buildText")
    val firstLine = buildText.take(start).count(_ == '\n') + 1
    firstLine until firstLine + code.linesIterator.size
  }

  protected def shouldBeRefused(compile: RefusedShortcutsCompile, definition: RefusedShortcutDefinition): Unit =
    withClue(compile.result.debugString) {
      compile.result.succeeded shouldBe false
      compile.buildFileLinesWithAnError should contain atLeastOneElementOf compile.linesOfEachDefinition(definition)
    }
}
