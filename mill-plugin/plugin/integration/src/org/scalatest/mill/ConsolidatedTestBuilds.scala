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

opaque type ConsolidatedTestName = String

object ConsolidatedTestName {

  def apply(name: String): ConsolidatedTestName = name

  extension (name: ConsolidatedTestName) {
    def value: String = name
  }
}

/** A reporter that a `ConsolidatedTest` module's output argument names. */
enum OutputReporter(val name: String, val outputName: String) {
  case HumanReadable extends OutputReporter("H", "human-readable output")
  case Json extends OutputReporter("J", "JSON output")
}

opaque type OutputArgument = String

object OutputArgument {

  def withoutPath(reporter: OutputReporter): OutputArgument = s".f(Consolidation.${reporter.name})"

  def to(reporter: OutputReporter, file: os.SubPath): OutputArgument = s""".f(Consolidation.${reporter.name}, "$file")"""

  extension (argument: OutputArgument) {
    def code: String = argument
  }
}

/** Where a test module trait comes in a test module's parents, relative to `ConsolidatedTest`. */
enum TestModuleTraitOrder {
  case BeforeTheConsolidatedTestTrait
  case AfterTheConsolidatedTestTrait
}

/** The traits that a `ConsolidatedTest` module's definition extends. */
opaque type ConsolidatedTestParents = String

object ConsolidatedTestParents {

  val onlyTheConsolidatedTestTrait: ConsolidatedTestParents = "org.scalatest.mill.ConsolidatedTest"

  def withSampleTests(order: TestModuleTraitOrder): ConsolidatedTestParents =
    order match {
      case TestModuleTraitOrder.BeforeTheConsolidatedTestTrait => s"SampleTests, $onlyTheConsolidatedTestTrait"
      case TestModuleTraitOrder.AfterTheConsolidatedTestTrait => s"$onlyTheConsolidatedTestTrait, SampleTests"
    }

  extension (parents: ConsolidatedTestParents) {
    def code: String = parents
  }
}

/** A member of a `ConsolidatedTest` module's definition, other than its arguments. */
opaque type ConsolidatedTestMember = String

object ConsolidatedTestMember {

  def childModule(name: ChildName): ConsolidatedTestMember = s"object ${name.value} extends Module"

  def task(name: ChildName): ConsolidatedTestMember = s"""def ${name.value}: T[String] = Task { "" }"""

  def commandWithoutParameters(name: ChildName): ConsolidatedTestMember = s"""def ${name.value}(): Task.Command[String] = Task.Command { "" }"""
  extension (member: ConsolidatedTestMember) {
    def code: String = member
  }
}

final class ConsolidatedTestDefinition private (build: FixtureBuild, name: ConsolidatedTestName) {

  def add(argument: OutputArgument): Unit =
    build.editBuild { text =>
      val start = text.indexOf(ConsolidatedTestDefinition.opening(name, ConsolidatedTestParents.onlyTheConsolidatedTestTrait))
      require(start >= 0, s"the build file does not hold a ConsolidatedTest module ${name.value}:\n$text")
      val endOfArguments = text.indexOf(ConsolidatedTestDefinition.closing, start)
      text.patch(endOfArguments, argument.code, 0)
    }
}

object ConsolidatedTestDefinition {

  private def opening(name: ConsolidatedTestName, parents: ConsolidatedTestParents): String = s"object ${name.value} extends ${parents.code} {"

  private val closing: String = "\n}"

  // The arguments come last, so that `add`, which inserts its code before the closing brace, extends them.
  def code(name: ConsolidatedTestName, parents: ConsolidatedTestParents, members: Seq[ConsolidatedTestMember], argumentsCode: String): String =
    (Seq(opening(name, parents), "  import org.scalatest.mill.Scalatest.Consolidation", "") ++
      members.flatMap(member => Seq(s"  ${member.code}", "")) ++
      Seq(s"  def arguments: Consolidation.Arguments = $argumentsCode")).mkString("\n") + closing

  def appendTo(build: FixtureBuild, name: ConsolidatedTestName, argumentsCode: String): ConsolidatedTestDefinition = {
    build.appendToBuild(code(name, ConsolidatedTestParents.onlyTheConsolidatedTestTrait, Nil, argumentsCode))
    new ConsolidatedTestDefinition(build, name)
  }
}

trait ConsolidatedTestBuilds extends FixtureBuilds { this: should.Matchers =>

  protected val integrationTests: ConsolidatedTestName = ConsolidatedTestName("integrationTests")

  protected def defineConsolidatedTest(
      build: FixtureBuild,
      name: ConsolidatedTestName,
      firstModule: ModuleReference,
      otherModules: ModuleReference*
  ): ConsolidatedTestDefinition =
    ConsolidatedTestDefinition.appendTo(
      build,
      name,
      s"Consolidation.select(${(firstModule +: otherModules).map(_.code).mkString(", ")})"
    )

  protected def defineConsolidatedTestWithArgumentsCode(build: FixtureBuild, name: ConsolidatedTestName, argumentsCode: String): Unit =
    ConsolidatedTestDefinition.appendTo(build, name, argumentsCode)

  // Mill prints the run command's signature only after the build compiles and the module resolves to the run command,
  // so matching it checks both.
  protected def shouldReportTheFurtherArgumentAsUnknown(result: MillCommandResult, argument: String): Unit =
    withClue(result.debugString) {
      result.consoleText should (include(s"Unknown argument: \"$argument\"") and include("Expected Signature:"))
    }

  // `scalatest/test` writes each worker's event log in the module directory, which is named after the module.
  protected def moduleDirectoriesOf(build: FixtureBuild, module: ModuleName): Set[os.SubPath] =
    build.eventLogFiles.flatMap(eventLog => moduleDirectoryOf(module, eventLog.subRelativeTo(build.workspace))).toSet

  private def moduleDirectoryOf(module: ModuleName, eventLog: os.SubPath): Option[os.SubPath] =
    eventLog.segments.indexOf(module.value) match {
      case -1 => None
      case index => Some(os.sub / eventLog.segments.take(index + 1))
    }
}
