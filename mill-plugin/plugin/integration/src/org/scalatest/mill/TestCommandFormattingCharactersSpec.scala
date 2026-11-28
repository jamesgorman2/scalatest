package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.Tag
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.HumanReadable

@HumanReadable
final class TestCommandFormattingCharactersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SharedFixtureBuilds with CoreTestCommandStep {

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

  // The cases' values are methods: the compiler builds this enum's cases at the start of the suite's constructor,
  // before testsTxt is assigned, so a case's constructor argument would read testsTxt as null.
  private enum HumanReadableOutputPlace {
    case OnStdout
    case InTestsTxt

    def description: String =
      this match {
        case OnStdout   => "on stdout"
        case InTestsTxt => s"in the file $testsTxt"
      }

    def areaTags: Seq[Tag] =
      this match {
        case OnStdout   => Nil
        case InTestsTxt => Seq(AreaTag.Json)
      }

    def colourMarkedLines(build: FixtureBuild, result: TestCommandResult): Seq[String] =
      this match {
        case OnStdout   => result.colourMarkedHumanReadableLines
        case InTestsTxt => os.read.lines(build.workspace / testsTxt).map(TestCommandResult.colourMarked)
      }
  }

  private def givenStackSpec(): Unit =
    Given("core.test holds StackSpec, an AnyFunSpec whose scope A stack holds the test pushes, which succeeds, and the test pops, which fails")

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
      lines.filter(TestCommandResult.carriesAColour) shouldBe empty
    }
  }

  private def trimmedLinesStartingWith(lineStart: String, lines: Seq[String]): Seq[String] =
    lines.map(_.trim).filter(_.startsWith(lineStart))

  private def linesFor(line: String, result: TestCommandResult): Seq[String] =
    trimmedLinesStartingWith(line, result.treeLines).filter(printed => printed == line || printed.startsWith(s"$line "))

  private def runLines(result: TestCommandResult): Seq[String] =
    trimmedLinesStartingWith("Run ", result.treeLines)

  // The root's line would come before the first module's line, where the tree's lines start.
  private def stdoutLinesStartingWithWhenTheTreePrinted(lineStart: String, result: TestCommandResult): Option[Seq[String]] =
    Option.when(result.treeLines.nonEmpty)(trimmedLinesStartingWith(lineStart, result.unprefixedStdoutLines))

  private def theLineShouldEndWithItsDuration(description: String, line: String, result: TestCommandResult): Unit = {
    Then(
      s"in the human-readable output on stdout, the line for $description should be $line followed by a space and the duration of $description in parentheses, such as $line (12 milliseconds)"
    )
    linesShouldBeOneEndingWithADuration(linesFor(line, result), line, result)
  }

  private def theStoppedRunsLineShouldEndWithItsDuration(result: TestCommandResult): Unit = {
    Then(
      "in the human-readable output on stdout, the line for the stopped run should be the run's line followed by a space and the run's duration in parentheses, such as Run 1: (850 milliseconds)"
    )
    linesShouldBeOneEndingWithADuration(runLines(result), "Run 1:", result)
  }

  private def linesShouldBeOneEndingWithADuration(lines: Seq[String], line: String, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      lines.map(Durations.replaced) shouldBe Seq(s"$line (<duration>)")
    }

  private def theLineShouldBe(description: String, line: String, result: TestCommandResult): Unit = {
    Then(s"in the human-readable output on stdout, the line for $description should be $line")
    withClue(result.debugString) {
      linesFor(line, result) shouldBe Seq(line)
    }
  }

  private def noLineShouldStartWith(lineStart: String, result: TestCommandResult): Unit = {
    Then(s"the human-readable output on stdout should hold no line starting $lineStart")
    withClue(result.debugString) {
      stdoutLinesStartingWithWhenTheTreePrinted(lineStart, result) shouldBe Some(Nil)
    }
  }

  private final case class NodeWithADuration(description: String, line: String)

  private val nodesWithADuration = Seq(
    NodeWithADuration("the test pushes", "- pushes"),
    NodeWithADuration("the scope A stack", "A stack"),
    NodeWithADuration("the suite StackSpec", "StackSpec:"),
    NodeWithADuration("the module core.test", "[core.test]")
  )

  private final case class NodeWithoutADuration(state: String, setUp: FixtureBuild => Unit, description: String, line: String)

  private val nodesWithoutADuration = Seq(
    NodeWithoutADuration(
      "StackSpec's scope A stack also holds the test peeks, which is ignored",
      _.replaceInSample("StackSpec.scala", """    it("pops") {""", Seq("""    ignore("peeks") {}""", "", """    it("pops") {""").mkString("\n")),
      "the test peeks",
      "- peeks !!! IGNORED !!!"
    ),
    NodeWithoutADuration("core.test fails to compile", _.addSuites("DoesNotCompile"), "the module core.test", "[core.test]")
  )

  private final case class HiddenNode(description: String, lineStart: String)

  private val hiddenNodes = Seq(
    HiddenNode("a run that completed", "Run 1:"),
    HiddenNode("the root, which has no error or output attached", "Consolidated tests:")
  )

  Feature("Formatting characters") {

    val outputsWithoutW =
      Seq(Seq("-oH") -> HumanReadableOutputPlace.OnStdout, Seq("-o", "-fH", "tests.txt") -> HumanReadableOutputPlace.InTestsTxt)

    for ((arguments, place) <- outputsWithoutW) {
      Scenario(s"Human-readable output ${place.description} without w is in colour", place.areaTags*) {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith(arguments*)(build.runTestCommand)

          theFailedPopsLineShouldBeRed(Then, place, build, result)
        }
      }
    }

    val outputsWithW =
      Seq(Seq("-oHw") -> HumanReadableOutputPlace.OnStdout, Seq("-o", "-fHw", "tests.txt") -> HumanReadableOutputPlace.InTestsTxt)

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
      Scenario(s"With d, the line for ${withADuration.description} ends with its duration") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          theLineShouldEndWithItsDuration(withADuration.description, withADuration.line, result)
        }
      }
    }

    for (withADuration <- nodesWithADuration) {
      Scenario(s"Without d, the line for ${withADuration.description} has no duration") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith("-oH")(build.runTestCommand)

          theLineShouldBe(withADuration.description, withADuration.line, result)
        }
      }
    }

    Scenario("With d, a stopped run's line ends with the run's duration") {
      withStackSpecBuild { build =>
        givenStackSpec()
        And("core.test also holds the suite HaltSuite, an AnyFunSuite whose one test halts requests that the run stop")
        build.addSuites("HaltSuite")
        val result = whenInvokedWith("-oHd")(build.runTestCommand)

        theStoppedRunsLineShouldEndWithItsDuration(result)
      }
    }

    for (hidden <- hiddenNodes) {
      Scenario(s"With d, the line of ${hidden.description} stays hidden") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          noLineShouldStartWith(hidden.lineStart, result)
        }
      }
    }

    for (withoutADuration <- nodesWithoutADuration) {
      Scenario(s"With d, the line for ${withoutADuration.description}, which has no duration, is unchanged") {
        withStackSpecBuild { build =>
          givenStackSpec()
          And(withoutADuration.state)
          withoutADuration.setUp(build)
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          theLineShouldBe(withoutADuration.description, withoutADuration.line, result)
        }
      }
    }

    Scenario("w on -oH leaves the file's colour", AreaTag.Json) {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith("-oHw", "-fH", "tests.txt")(build.runTestCommand)

        noLineShouldCarryAColour(Then, HumanReadableOutputPlace.OnStdout, build, result)
        theFailedPopsLineShouldBeRed(And, HumanReadableOutputPlace.InTestsTxt, build, result)
      }
    }
  }
}
