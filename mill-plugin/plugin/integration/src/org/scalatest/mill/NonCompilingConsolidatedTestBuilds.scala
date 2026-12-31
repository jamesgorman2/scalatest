package org.scalatest.mill

import org.scalatest.matchers.should

import scala.util.matching.Regex

/**
 * The code of a `ConsolidatedTest` module definition that does not compile, and of a near-copy that compiles. The
 * near-copy differs only in the reserved name or the test module trait.
 */
final case class NonCompilingConsolidatedTestCode(nonCompiling: String, nearCopy: String)

object NonCompilingConsolidatedTestCode {

  private val argumentsSelectingCoreIt: String = "Consolidation.select(core.it)"

  def withAReservedName(
      name: ConsolidatedTestName,
      member: ChildName => ConsolidatedTestMember,
      nearCopyName: ChildName,
      reservedName: ChildName
  ): NonCompilingConsolidatedTestCode = {
    def consolidatedTestWith(memberName: ChildName): String =
      ConsolidatedTestDefinition.code(name, ConsolidatedTestParents.onlyTheConsolidatedTestTrait, Seq(member(memberName)), argumentsSelectingCoreIt)
    NonCompilingConsolidatedTestCode(nonCompiling = consolidatedTestWith(reservedName), nearCopy = consolidatedTestWith(nearCopyName))
  }

  def ofATestModuleThatIsAConsolidatedTest(name: ConsolidatedTestName, order: TestModuleTraitOrder): NonCompilingConsolidatedTestCode =
    NonCompilingConsolidatedTestCode(
      nonCompiling = consolidatedTestInASampleModule(name, ConsolidatedTestParents.withSampleTests(order)),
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

enum NonCompilingConsolidatedTestDefinition(val code: NonCompilingConsolidatedTestCode) {

  case ChildModuleNamedConsolidated
      extends NonCompilingConsolidatedTestDefinition(
        NonCompilingConsolidatedTestCode.withAReservedName(
          ConsolidatedTestName("childModuleNamedConsolidated"),
          ConsolidatedTestMember.childModule,
          nearCopyName = ChildName("reports"),
          reservedName = ChildName("consolidated")
        )
      )

  case TaskNamedConsolidated
      extends NonCompilingConsolidatedTestDefinition(
        NonCompilingConsolidatedTestCode.withAReservedName(
          ConsolidatedTestName("taskNamedConsolidated"),
          ConsolidatedTestMember.task,
          nearCopyName = ChildName("summary"),
          reservedName = ChildName("consolidated")
        )
      )

  case CommandNamedConsolidatedWithoutParameters
      extends NonCompilingConsolidatedTestDefinition(
        NonCompilingConsolidatedTestCode.withAReservedName(
          ConsolidatedTestName("commandNamedConsolidated"),
          ConsolidatedTestMember.commandWithoutParameters,
          nearCopyName = ChildName("summarise"),
          reservedName = ChildName("consolidated")
        )
      )

  case TestModuleTraitBeforeTheConsolidatedTestTrait
      extends NonCompilingConsolidatedTestDefinition(
        NonCompilingConsolidatedTestCode.ofATestModuleThatIsAConsolidatedTest(ConsolidatedTestName("testModuleTraitFirst"), TestModuleTraitOrder.BeforeTheConsolidatedTestTrait)
      )

  case TestModuleTraitAfterTheConsolidatedTestTrait
      extends NonCompilingConsolidatedTestDefinition(
        NonCompilingConsolidatedTestCode.ofATestModuleThatIsAConsolidatedTest(ConsolidatedTestName("testModuleTraitLast"), TestModuleTraitOrder.AfterTheConsolidatedTestTrait)
      )
}

/** The one compile that every test of a non-compiling definition reads. */
final case class CompileOfNonCompilingDefinitions(result: MillCommandResult, linesOfEachDefinition: Map[NonCompilingConsolidatedTestDefinition, Range]) {

  def buildFileLinesWithAnError: Set[Int] =
    CompileOfNonCompilingDefinitions.errorPosition.findAllMatchIn(result.consoleText).map(_.group(1).toInt).toSet
}

object CompileOfNonCompilingDefinitions {

  // Matches the build file line and column that Mill gives for each compile error, not the compiler's message.
  private val errorPosition: Regex = """\[error\] build\.mill:(\d+):\d+""".r
}

trait NonCompilingConsolidatedTestBuilds extends ConsolidatedTestBuilds { this: should.Matchers =>

  // The compiler's override checks report every non-compiling definition in one compile. The rest of the build does not
  // use a definition's names. So the near-copies compiling shows that each non-compiling definition fails only because
  // of its reserved name or its test module trait.
  protected def compileWithEveryNonCompilingDefinition(build: FixtureBuild): CompileOfNonCompilingDefinitions = {
    val definitions = NonCompilingConsolidatedTestDefinition.values.toSeq
    val unchanged = build.buildText
    definitions.foreach(definition => build.appendToBuild(definition.code.nearCopy))
    build.compile()
    build.editBuild(_ => unchanged)
    definitions.foreach(definition => build.appendToBuild(definition.code.nonCompiling))
    val buildText = build.buildText
    CompileOfNonCompilingDefinitions(build.tryCompile(), definitions.map(definition => definition -> linesOf(buildText, definition.code.nonCompiling)).toMap)
  }

  private def linesOf(buildText: String, code: String): Range = {
    val start = buildText.indexOf(code)
    require(start >= 0, s"the build file does not hold the definition\n$code\n:\n$buildText")
    val firstLine = buildText.take(start).count(_ == '\n') + 1
    firstLine until firstLine + code.linesIterator.size
  }

  protected def shouldFailToCompile(compile: CompileOfNonCompilingDefinitions, definition: NonCompilingConsolidatedTestDefinition): Unit =
    withClue(compile.result.debugString) {
      compile.result.succeeded shouldBe false
      compile.buildFileLinesWithAnError should contain atLeastOneElementOf compile.linesOfEachDefinition(definition)
    }
}
