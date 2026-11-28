package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.Tag
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.HumanReadable

import scala.util.matching.Regex

@HumanReadable
final class TestCommandFormattingCharactersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SharedFixtureBuilds {

  private val testsTxt: os.SubPath = os.sub / "tests.txt"

  private val sharedStackSpecBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.formattingCharacters, WorkspaceReset.noModuleFolders.and(WorkspaceReset.nothingAt(testsTxt)))(addStackSpec)

  private def withStackSpecBuild[A](test: FixtureBuild => A): A =
    withFixtureBuild(FixtureName.formattingCharacters) { build =>
      addStackSpec(build)
      test(build)
    }

  private def addStackSpec(build: FixtureBuild): Unit = build.addSuites("StackSpec")

  private val failedPopsLine: String = "- pops *** FAILED ***"

  private val colourMarker: Regex = """\{(red|green|yellow|cyan|reset|sgr [^}]*)\}""".r

  private final case class HumanReadableOutputPlace(
      description: String,
      areaTags: Seq[Tag],
      colourMarkedLines: (FixtureBuild, TestCommandResult) => Seq[String]
  )

  private val onStdout: HumanReadableOutputPlace =
    HumanReadableOutputPlace("on stdout", Nil, (_, result) => result.colourMarkedHumanReadableLines)

  private val inTestsTxt: HumanReadableOutputPlace =
    HumanReadableOutputPlace(
      s"in the file $testsTxt",
      Seq(AreaTag.Json),
      (build, _) => os.read.lines(build.workspace / testsTxt).map(TestCommandResult.colourMarked)
    )

  private def givenStackSpec(): Unit =
    Given("core.test holds StackSpec, an AnyFunSpec whose scope A stack holds the test pushes, which succeeds, and the test pops, which fails")

  private def whenInvokedWith(arguments: String*)(run: Seq[String] => TestCommandResult): TestCommandResult = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    run(testCommandArguments)
  }

  private def theFailedPopsLineShouldBeRed(keyword: String => Unit, place: HumanReadableOutputPlace, build: FixtureBuild, result: TestCommandResult): Unit = {
    keyword(s"in the human-readable output ${place.description}, the line $failedPopsLine should be red")
    withClue(result.debugString) {
      place.colourMarkedLines(build, result).map(_.trim).filter(_.contains(failedPopsLine)) shouldBe Seq(s"{red}$failedPopsLine{reset}")
    }
  }

  private def noLineShouldCarryAColour(keyword: String => Unit, place: HumanReadableOutputPlace, build: FixtureBuild, result: TestCommandResult): Unit = {
    keyword(s"no line of the human-readable output ${place.description} should carry a colour")
    val lines = place.colourMarkedLines(build, result)
    withClue(result.debugString) {
      lines.map(_.trim) should contain(failedPopsLine)
      lines.filter(line => colourMarker.findFirstIn(line).isDefined) shouldBe empty
    }
  }

  private def linesFor(nodeLine: String, result: TestCommandResult): Seq[String] =
    result.treeLines.map(_.trim).filter(line => line == nodeLine || line.startsWith(s"$nodeLine "))

  private def theLineShouldEndWithItsDuration(node: String, nodeLine: String, result: TestCommandResult): Unit = {
    Then(
      s"in the human-readable output on stdout, the line for $node should be $nodeLine followed by a space and the duration of $node in parentheses, such as $nodeLine (12 milliseconds)"
    )
    withClue(result.debugString) {
      linesFor(nodeLine, result).map(Durations.replaced) shouldBe Seq(s"$nodeLine (<duration>)")
    }
  }

  private def theLineShouldBe(node: String, nodeLine: String, result: TestCommandResult): Unit = {
    Then(s"in the human-readable output on stdout, the line for $node should be $nodeLine")
    withClue(result.debugString) {
      linesFor(nodeLine, result) shouldBe Seq(nodeLine)
    }
  }

  private final case class NodeWithADuration(node: String, nodeLine: String)

  private val nodesWithADuration = Seq(
    NodeWithADuration("the test pushes", "- pushes"),
    NodeWithADuration("the scope A stack", "A stack"),
    NodeWithADuration("the suite StackSpec", "StackSpec:"),
    NodeWithADuration("the module core.test", "[core.test]")
  )

  private final case class NodeWithoutADuration(state: String, setUp: FixtureBuild => Unit, node: String, nodeLine: String)

  private val nodesWithoutADuration = Seq(
    NodeWithoutADuration(
      "StackSpec's scope A stack also holds the test peeks, which is ignored",
      _.replaceInSample("StackSpec.scala", """    it("pops") {""", Seq("""    ignore("peeks") {}""", "", """    it("pops") {""").mkString("\n")),
      "the test peeks",
      "- peeks !!! IGNORED !!!"
    ),
    NodeWithoutADuration("core.test fails to compile", _.addSuites("DoesNotCompile"), "the module core.test", "[core.test]")
  )

  private final case class HiddenNode(node: String, lineStart: String)

  private val hiddenNodes = Seq(
    HiddenNode("a run that completed", "Run 1:"),
    HiddenNode("the root, which has no error or output attached", "Consolidated tests:")
  )

  Feature("Formatting characters") {

    val outputsWithoutW = Seq(Seq("-oH") -> onStdout, Seq("-o", "-fH", "tests.txt") -> inTestsTxt)

    for ((arguments, place) <- outputsWithoutW) {
      Scenario(s"Human-readable output ${place.description} without w is in colour", place.areaTags*) {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          theFailedPopsLineShouldBeRed(Then, place, build, result)
        }
      }
    }

    val outputsWithW = Seq(Seq("-oHw") -> onStdout, Seq("-o", "-fHw", "tests.txt") -> inTestsTxt)

    for ((arguments, place) <- outputsWithW) {
      Scenario(s"Human-readable output ${place.description} with w has no colour", place.areaTags*) {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          noLineShouldCarryAColour(Then, place, build, result)
        }
      }
    }

    for (withADuration <- nodesWithADuration) {
      Scenario(s"With d, the line for ${withADuration.node} ends with its duration") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          theLineShouldEndWithItsDuration(withADuration.node, withADuration.nodeLine, result)
        }
      }
    }

    for (withADuration <- nodesWithADuration) {
      Scenario(s"Without d, the line for ${withADuration.node} has no duration") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith("-oH")(build.runTestCommand)

          theLineShouldBe(withADuration.node, withADuration.nodeLine, result)
        }
      }
    }

    Scenario("With d, a stopped run's line ends with the run's duration") {
      withStackSpecBuild { build =>
        givenStackSpec()
        And("core.test also holds the suite HaltSuite, an AnyFunSuite whose one test halts requests that the run stop")
        build.addSuites("HaltSuite")
        val result = whenInvokedWith("-oHd")(build.runTestCommand)

        Then(
          "in the human-readable output on stdout, the line for the stopped run should be the run's line followed by a space and the run's duration in parentheses, such as Run 1: (850 milliseconds)"
        )
        withClue(result.debugString) {
          result.treeLines.map(_.trim).filter(_.startsWith("Run ")).map(Durations.replaced) shouldBe Seq("Run 1: (<duration>)")
        }
      }
    }

    for (hidden <- hiddenNodes) {
      Scenario(s"With d, the line of ${hidden.node} stays hidden") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          Then(s"the human-readable output on stdout should hold no line starting ${hidden.lineStart}")
          // The root's line would come before the first module's line, where the tree's lines start.
          val stdoutLines = result.stdoutLines.map(line => TestCommandResult.millPrefix.replaceFirstIn(line, "").trim)
          withClue(result.debugString) {
            result.treeLines should not be empty
            stdoutLines.filter(_.startsWith(hidden.lineStart)) shouldBe empty
          }
        }
      }
    }

    for (withoutADuration <- nodesWithoutADuration) {
      Scenario(s"With d, the line for ${withoutADuration.node}, which has no duration, is unchanged") {
        withStackSpecBuild { build =>
          givenStackSpec()
          And(withoutADuration.state)
          withoutADuration.setUp(build)
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          theLineShouldBe(withoutADuration.node, withoutADuration.nodeLine, result)
        }
      }
    }

    Scenario("w on -oH leaves the file's colour", AreaTag.Json) {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith("-oHw", "-fH", "tests.txt")(build.runTestCommand)

        noLineShouldCarryAColour(Then, onStdout, build, result)
        theFailedPopsLineShouldBeRed(And, inTestsTxt, build, result)
      }
    }
  }
}
