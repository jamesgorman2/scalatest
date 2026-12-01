package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import scala.collection.mutable

final class FormattingCharactersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps {

  private val moduleDescription: String = "the module core.test"

  private val moduleLine: String = "[core.test]"

  private val stackSpec: SampleSuite = SampleSuite("StackSpec", Seq(SampleTest("pushes"), SampleTest("pops", failureMessage = Some("the stack was empty"))))

  private def givenTheStackSpecBackground(): SampleJvmModules = {
    givenABuildThatAddsThePlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSpec, " +
        "an AnyFunSpec whose scope A stack holds the test pushes, which succeeds, and the test pops, which fails"
    )
    val modules = new SampleJvmModules
    modules.add("core.test", Seq(stackSpec))
    andEachArgumentReachesMillAsWritten()
    modules
  }

  /** The human-readable output that the stdout argument's characters give, of a run of core.test's module. */
  private def whenInvokedWith(modules: SampleJvmModules, stdoutArgument: String): Seq[String] = {
    val arguments = Seq("core.test", stdoutArgument)
    When(s"mill scalatest/test ${arguments.mkString(" ")} is invoked")
    val stdoutCharacters = TestCommandArguments
      .parse(arguments, TestCommandUnderTest.workspaceRoot)
      .getOrElse(fail(s"the test command rejects ${arguments.mkString(" ")}"))
      .stdoutCharacters
    val consolidationUnderTest = new ConsolidationUnderTest(() => modules.now())
    modules.run("core.test", consolidationUnderTest.consolidation)
    consolidationUnderTest.consolidation.end()
    val stdout = mutable.Buffer.empty[String]
    consolidationUnderTest.consolidation.write(Vector(stdoutCharacters.humanReadableWriter(line => stdout += line)))
    stdout.toSeq
  }

  private def withDurationsReplaced(line: String): String = line.replaceAll("""\d+ milliseconds?""", "<duration>")

  Feature("Formatting characters") {

    Scenario(s"With d, the line for $moduleDescription ends with its duration") {
      val modules = givenTheStackSpecBackground()
      val stdout = whenInvokedWith(modules, "-oHd")
      val linesForTheModule = HumanReadableLines.withoutColourOrIndent(stdout).filter(line => line == moduleLine || line.startsWith(s"$moduleLine "))

      Then(
        s"in the human-readable output on stdout, the line for $moduleDescription should be $moduleLine followed by a space and the duration of " +
          s"$moduleDescription in parentheses, such as $moduleLine (12 milliseconds)"
      )
      linesForTheModule.map(withDurationsReplaced) shouldBe Seq(s"$moduleLine (<duration>)")
    }
  }
}
