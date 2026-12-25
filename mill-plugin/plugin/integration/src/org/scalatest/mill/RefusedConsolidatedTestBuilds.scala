package org.scalatest.mill

import org.scalatest.matchers.should

import scala.util.matching.Regex

/**
 * The code of a `ConsolidatedTest` module definition that the plugin refuses, and of a near-copy that differs only in the
 * reserved name or the test module trait.
 */
final case class RefusedConsolidatedTestCode(refused: String, nearCopy: String)

object RefusedConsolidatedTestCode {

  private val argumentsSelectingCoreIt: String = "Consolidation.select(core.it)"

  def withAReservedName(
      name: ConsolidatedTestName,
      member: ChildName => ConsolidatedTestMember,
      nearCopyName: ChildName,
      reservedName: ChildName
  ): RefusedConsolidatedTestCode = {
    def consolidatedTestWith(memberName: ChildName): String =
      ConsolidatedTestDefinition.code(name, ConsolidatedTestParents.onlyTheConsolidatedTestTrait, Seq(member(memberName)), argumentsSelectingCoreIt)
    RefusedConsolidatedTestCode(refused = consolidatedTestWith(reservedName), nearCopy = consolidatedTestWith(nearCopyName))
  }

  def ofATestModuleThatIsAConsolidatedTest(name: ConsolidatedTestName, order: TestModuleTraitOrder): RefusedConsolidatedTestCode =
    RefusedConsolidatedTestCode(
      refused = consolidatedTestInASampleModule(name, ConsolidatedTestParents.withSampleTests(order)),
      nearCopy = consolidatedTestInASampleModule(name, ConsolidatedTestParents.onlyTheConsolidatedTestTrait)
    )

  // The fixture's test module trait `SampleTests` belongs to `SampleModule`, so only a child of a module extending
  // `SampleModule` can mix it in.
  private def consolidatedTestInASampleModule(name: ConsolidatedTestName, parents: ConsolidatedTestParents): String =
    Seq(
      s"object ${name.value}Module extends SampleModule {",
      indented(1)(ConsolidatedTestDefinition.code(name, parents, Nil, argumentsSelectingCoreIt)),
      "}"
    ).mkString("\n")
}

enum RefusedConsolidatedTestDefinition(val code: RefusedConsolidatedTestCode) {

  case ChildModuleNamedConsolidated
      extends RefusedConsolidatedTestDefinition(
        RefusedConsolidatedTestCode.withAReservedName(
          ConsolidatedTestName("childModuleNamedConsolidated"),
          ConsolidatedTestMember.childModule,
          nearCopyName = ChildName("reports"),
          reservedName = ChildName("consolidated")
        )
      )

  case TaskNamedConsolidated
      extends RefusedConsolidatedTestDefinition(
        RefusedConsolidatedTestCode.withAReservedName(
          ConsolidatedTestName("taskNamedConsolidated"),
          ConsolidatedTestMember.task,
          nearCopyName = ChildName("summary"),
          reservedName = ChildName("consolidated")
        )
      )

  case CommandNamedConsolidatedWithoutParameters
      extends RefusedConsolidatedTestDefinition(
        RefusedConsolidatedTestCode.withAReservedName(
          ConsolidatedTestName("commandNamedConsolidated"),
          ConsolidatedTestMember.commandWithoutParameters,
          nearCopyName = ChildName("summarise"),
          reservedName = ChildName("consolidated")
        )
      )

  case TestModuleTraitBeforeTheConsolidatedTestTrait
      extends RefusedConsolidatedTestDefinition(
        RefusedConsolidatedTestCode.ofATestModuleThatIsAConsolidatedTest(ConsolidatedTestName("testModuleTraitFirst"), TestModuleTraitOrder.BeforeTheConsolidatedTestTrait)
      )

  case TestModuleTraitAfterTheConsolidatedTestTrait
      extends RefusedConsolidatedTestDefinition(
        RefusedConsolidatedTestCode.ofATestModuleThatIsAConsolidatedTest(ConsolidatedTestName("testModuleTraitLast"), TestModuleTraitOrder.AfterTheConsolidatedTestTrait)
      )
}

/** The one compile that every refusal test reads. */
final case class RefusedConsolidatedTestsCompile(result: MillCommandResult, linesOfEachDefinition: Map[RefusedConsolidatedTestDefinition, Range]) {

  def buildFileLinesWithAnError: Set[Int] =
    RefusedConsolidatedTestsCompile.errorPosition.findAllMatchIn(result.consoleText).map(_.group(1).toInt).toSet
}

object RefusedConsolidatedTestsCompile {

  // Matches the build file line and column that Mill gives for each compile error, not the compiler's message.
  private val errorPosition: Regex = """\[error\] build\.mill:(\d+):\d+""".r
}

trait RefusedConsolidatedTestBuilds extends ConsolidatedTestBuilds { this: should.Matchers =>

  // The compiler's override checks report every refused definition in one compile. The rest of the build does not use
  // a definition's names. So the near-copies compiling shows that each refused definition fails only because of its
  // reserved name or its test module trait.
  protected def compileWithEveryRefusedDefinition(build: FixtureBuild): RefusedConsolidatedTestsCompile = {
    val definitions = RefusedConsolidatedTestDefinition.values.toSeq
    val unchanged = build.buildText
    definitions.foreach(definition => build.appendToBuild(definition.code.nearCopy))
    build.compile()
    build.editBuild(_ => unchanged)
    definitions.foreach(definition => build.appendToBuild(definition.code.refused))
    val buildText = build.buildText
    RefusedConsolidatedTestsCompile(build.tryCompile(), definitions.map(definition => definition -> linesOf(buildText, definition.code.refused)).toMap)
  }

  private def linesOf(buildText: String, code: String): Range = {
    val start = buildText.indexOf(code)
    require(start >= 0, s"the build file does not hold the definition\n$code\n:\n$buildText")
    val firstLine = buildText.take(start).count(_ == '\n') + 1
    firstLine until firstLine + code.linesIterator.size
  }

  protected def shouldBeRefused(compile: RefusedConsolidatedTestsCompile, definition: RefusedConsolidatedTestDefinition): Unit =
    withClue(compile.result.debugString) {
      compile.result.succeeded shouldBe false
      compile.buildFileLinesWithAnError should contain atLeastOneElementOf compile.linesOfEachDefinition(definition)
    }
}
