package org.scalatest.mill

import org.scalatest.matchers.should

import scala.util.matching.Regex

/**
 * A test command shortcut's definition that the plugin refuses, and its near-copy, which differs from it only in the
 * reserved name or the test module trait that the plugin refuses.
 */
final case class RefusedShortcutDefinition(refused: String, nearCopy: String)

/** The one compile of a build that holds every refused definition, and the build file lines where each one sits. */
final case class RefusedShortcutsCompile(result: MillCommandResult, linesOfEachDefinition: Map[RefusedShortcutDefinition, Range]) {

  def buildFileLinesWithAnError: Set[Int] =
    RefusedShortcutsCompile.errorPosition.findAllMatchIn(result.consoleText).map(_.group(1).toInt).toSet
}

object RefusedShortcutsCompile {

  // Matches the build file line and column that Mill gives for each compile error, not the compiler's message.
  private val errorPosition: Regex = """\[error\] build\.mill:(\d+):\d+""".r
}

trait RefusedShortcutBuilds extends TestCommandShortcutBuilds { this: should.Matchers =>

  private val argumentsSelectingCoreIt: String = "Consolidation.select(core.it)"

  protected val childModuleNamedModules: RefusedShortcutDefinition =
    shortcutWithAReservedName(
      ShortcutName("childModuleNamedModules"),
      ShortcutMember.childModule,
      nearCopyName = ChildName("reports"),
      reservedName = ChildName("modules")
    )

  protected val taskNamedConsolidated: RefusedShortcutDefinition =
    shortcutWithAReservedName(
      ShortcutName("taskNamedConsolidated"),
      ShortcutMember.task,
      nearCopyName = ChildName("summary"),
      reservedName = ChildName("consolidated")
    )

  protected val commandNamedConsolidatedWithoutParameters: RefusedShortcutDefinition =
    shortcutWithAReservedName(
      ShortcutName("commandNamedConsolidated"),
      ShortcutMember.commandWithoutParameters,
      nearCopyName = ChildName("summarise"),
      reservedName = ChildName("consolidated")
    )

  protected val testModuleTraitBeforeTheShortcutTrait: RefusedShortcutDefinition =
    testModuleThatIsAShortcut(ShortcutName("testModuleTraitFirst"), TestModuleTraitOrder.BeforeTheShortcutTrait)

  protected val testModuleTraitAfterTheShortcutTrait: RefusedShortcutDefinition =
    testModuleThatIsAShortcut(ShortcutName("testModuleTraitLast"), TestModuleTraitOrder.AfterTheShortcutTrait)

  private val refusedDefinitions: Seq[RefusedShortcutDefinition] = Seq(
    childModuleNamedModules,
    taskNamedConsolidated,
    commandNamedConsolidatedWithoutParameters,
    testModuleTraitBeforeTheShortcutTrait,
    testModuleTraitAfterTheShortcutTrait
  )

  private def shortcutWithAReservedName(
      shortcut: ShortcutName,
      member: ChildName => ShortcutMember,
      nearCopyName: ChildName,
      reservedName: ChildName
  ): RefusedShortcutDefinition =
    RefusedShortcutDefinition(
      refused = TestCommandShortcutDefinition.code(shortcut, ShortcutParents.onlyTheShortcutTrait, Seq(member(reservedName)), argumentsSelectingCoreIt),
      nearCopy = TestCommandShortcutDefinition.code(shortcut, ShortcutParents.onlyTheShortcutTrait, Seq(member(nearCopyName)), argumentsSelectingCoreIt)
    )

  private def testModuleThatIsAShortcut(shortcut: ShortcutName, order: TestModuleTraitOrder): RefusedShortcutDefinition =
    RefusedShortcutDefinition(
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

  // The compiler's override checks report every refused definition in one compile. Each near-copy keeps its refused
  // definition's names, which nothing else in the build uses, so the near-copies compiling shows that each refused
  // definition fails only because of its reserved name or its test module trait.
  protected def compileWithEveryRefusedDefinition(build: FixtureBuild): RefusedShortcutsCompile = {
    val unchanged = build.buildText
    refusedDefinitions.foreach(definition => build.appendToBuild(definition.nearCopy))
    build.compile()
    build.editBuild(_ => unchanged)
    refusedDefinitions.foreach(definition => build.appendToBuild(definition.refused))
    val buildText = build.buildText
    RefusedShortcutsCompile(build.tryCompile(), refusedDefinitions.map(definition => definition -> linesOf(buildText, definition.refused)).toMap)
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
