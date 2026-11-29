package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.Tag
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.HumanReadableOutputPlace.InFile
import org.scalatest.mill.HumanReadableOutputPlace.InTestsTxt
import org.scalatest.mill.HumanReadableOutputPlace.OnStdout
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.HumanReadable

@HumanReadable
final class TestCommandFormattingCharactersSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with SharedFixtureBuilds
    with FixtureBuildSteps
    with CoreTestCommandStep
    with HumanReadableOutputSteps {

  private val sharedStackSpecBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.formattingCharacters, WorkspaceReset.noModuleFolders.and(WorkspaceReset.nothingAt(HumanReadableOutputFile.testsTxt)))(
      addStackSpec
    )

  private def withStackSpecBuild[A](test: FixtureBuild => A): A =
    withFixtureBuild(FixtureName.formattingCharacters) { build =>
      addStackSpec(build)
      test(build)
    }

  private def addStackSpec(build: FixtureBuild): Unit = build.addSuites("StackSpec")

  private def areaTagsOf(place: HumanReadableOutputPlace): Seq[Tag] =
    place match {
      case OnStdout => Nil
      case InFile(_) => Seq(AreaTag.Json)
    }

  private def givenTheBackground(): Unit = {
    givenABuildThatAddsTheMillPlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSpec, " +
        "an AnyFunSpec whose scope A stack holds the test pushes, which succeeds, and the test pops, which fails"
    )
    andEachArgumentReachesMillAsWritten()
  }

  private def trimmedLinesStartingWith(lineStart: String, lines: Seq[String]): Seq[String] =
    lines.map(_.trim).filter(_.startsWith(lineStart))

  private def linesFor(line: String, trimmedLines: Seq[String]): Seq[String] =
    trimmedLines.filter(printed => printed == line || printed.startsWith(s"$line "))

  private def runLines(result: TestCommandResult): Seq[String] =
    trimmedLinesStartingWith("Run ", result.treeLines)

  private def theLineShouldEndWithItsDuration(
      keyword: String => Unit,
      place: HumanReadableOutputPlace,
      node: NodeWithADuration,
      build: FixtureBuild,
      result: TestCommandResult
  ): Unit = {
    keyword(
      s"in the human-readable output ${place.location}, the line for ${node.description} should be ${node.line} followed by a space and the duration of ${node.description} in parentheses, such as ${node.line} (12 milliseconds)"
    )
    linesShouldBeOneEndingWithADuration(linesFor(node.line, place.trimmedUncolouredLines(build, result)), node.line, result)
  }

  private def theStoppedRunsLineShouldEndWithItsDuration(keyword: String => Unit, result: TestCommandResult): Unit = {
    keyword(
      "in the human-readable output on stdout, the line for the stopped run should be the run's line followed by a space and the run's duration in parentheses, such as Run 1: (850 milliseconds)"
    )
    linesShouldBeOneEndingWithADuration(runLines(result), "Run 1:", result)
  }

  private def linesShouldBeOneEndingWithADuration(lines: Seq[String], line: String, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      lines.map(Durations.replaced) shouldBe Seq(s"$line (<duration>)")
    }

  private def theLineShouldBe(keyword: String => Unit, description: String, line: String, result: TestCommandResult): Unit = {
    keyword(s"in the human-readable output on stdout, the line for $description should be $line")
    withClue(result.debugString) {
      linesFor(line, result.treeLines.map(_.trim)) shouldBe Seq(line)
    }
  }

  private def noLineShouldStartWith(keyword: String => Unit, lineStart: String, result: TestCommandResult): Unit = {
    keyword(s"the human-readable output on stdout should hold no line starting $lineStart")
    withClue(result.debugString) {
      // Without a printed tree, the check below would pass vacuously.
      result.treeLines should not be empty
      // The root's line would come before the first module's line, where the tree's lines start, so search all of stdout.
      trimmedLinesStartingWith(lineStart, result.unprefixedStdoutLines) shouldBe empty
    }
  }

  private final case class HumanReadableOutputArguments(arguments: Seq[String], place: HumanReadableOutputPlace)

  private final case class NodeWithADuration(description: String, line: String)

  private val pushesWithADuration: NodeWithADuration = NodeWithADuration("the test pushes", "- pushes")

  private val nodesWithADuration = Seq(
    pushesWithADuration,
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

    val outputsWithoutW = Seq(
      HumanReadableOutputArguments(Seq("-oH"), OnStdout),
      HumanReadableOutputArguments(Seq("-o", "-fH", "tests.txt"), InTestsTxt)
    )

    for (output <- outputsWithoutW) {
      Scenario(s"Human-readable output ${output.place.location} without w is in colour", areaTagsOf(output.place)*) {
        sharedStackSpecBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(output.arguments*)(build.runTestCommand)

          theFailedPopsLineShouldBeRed(Then, output.place, build, result)
        }
      }
    }

    val outputsWithW = Seq(
      HumanReadableOutputArguments(Seq("-oHw"), OnStdout),
      HumanReadableOutputArguments(Seq("-o", "-fHw", "tests.txt"), InTestsTxt)
    )

    for (output <- outputsWithW) {
      Scenario(s"Human-readable output ${output.place.location} with w has no colour", areaTagsOf(output.place)*) {
        sharedStackSpecBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(output.arguments*)(build.runTestCommand)

          noLineShouldCarryAColour(Then, output.place, build, result)
        }
      }
    }

    for (withADuration <- nodesWithADuration) {
      Scenario(s"With d, the line for ${withADuration.description} ends with its duration") {
        sharedStackSpecBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          theLineShouldEndWithItsDuration(Then, OnStdout, withADuration, build, result)
        }
      }
    }

    Scenario(s"With d on -fH, the line for ${pushesWithADuration.description} in the file tests.txt ends with its duration", AreaTag.Json) {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-o", "-fHd", "tests.txt")(build.runTestCommand)

        theLineShouldEndWithItsDuration(Then, InTestsTxt, pushesWithADuration, build, result)
      }
    }

    for (withADuration <- nodesWithADuration) {
      Scenario(s"Without d, the line for ${withADuration.description} has no duration") {
        sharedStackSpecBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith("-oH")(build.runTestCommand)

          theLineShouldBe(Then, withADuration.description, withADuration.line, result)
        }
      }
    }

    Scenario("With d, a stopped run's line ends with the run's duration") {
      withStackSpecBuild { build =>
        givenTheBackground()
        And("core.test also holds the suite HaltSuite, an AnyFunSuite whose one test halts requests that the run stop")
        build.addSuites("HaltSuite")
        val result = whenInvokedWith("-oHd")(build.runTestCommand)

        theStoppedRunsLineShouldEndWithItsDuration(Then, result)
      }
    }

    for (hidden <- hiddenNodes) {
      Scenario(s"With d, the line of ${hidden.description} stays hidden") {
        sharedStackSpecBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          noLineShouldStartWith(Then, hidden.lineStart, result)
        }
      }
    }

    for (withoutADuration <- nodesWithoutADuration) {
      Scenario(s"With d, the line for ${withoutADuration.description}, which has no duration, is unchanged") {
        withStackSpecBuild { build =>
          givenTheBackground()
          And(withoutADuration.state)
          withoutADuration.setUp(build)
          val result = whenInvokedWith("-oHd")(build.runTestCommand)

          theLineShouldBe(Then, withoutADuration.description, withoutADuration.line, result)
        }
      }
    }

    Scenario("w on -oH leaves the file's colour", AreaTag.Json) {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHw", "-fH", "tests.txt")(build.runTestCommand)

        noLineShouldCarryAColour(Then, OnStdout, build, result)
        theFailedPopsLineShouldBeRed(And, InTestsTxt, build, result)
      }
    }
  }
}
