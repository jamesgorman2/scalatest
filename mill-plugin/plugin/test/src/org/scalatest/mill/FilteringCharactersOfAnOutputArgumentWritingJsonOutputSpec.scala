package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.Assertion
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.FilteringCharacter
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class FilteringCharactersOfAnOutputArgumentWritingJsonOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val passed: Path = Path.of("passed.json")

  private final case class OtherOutput(description: String, argument: String, letter: OutputLetter, file: Path, shouldShowTestPushes: String => Assertion)

  private val otherOutputs: Seq[OtherOutput] = Seq(
    OtherOutput("JSON output", "-fJ", OutputLetter.Json, Path.of("all.json"), jsonShouldShowTestPushes),
    OtherOutput("human-readable output", "-fH", OutputLetter.HumanReadable, Path.of("tests.txt"), humanReadableShouldShowTestPushes)
  )

  private def jsonShouldShowTestPushes(text: String): Assertion = testsNamedPushesIn(text) should not be empty

  private def testsNamedPushesIn(jsonText: String): Seq[JsonOutputNode] = JsonOutputRoot.read(jsonText).testNodesNamed("pushes")

  private def humanReadableShouldShowTestPushes(text: String): Assertion =
    HumanReadableLines.withoutColourOrIndent(text.linesIterator.toSeq) should contain("- pushes")

  private def givenTheBackground(): (Consolidation, OutputFile) = {
    Given("test `pushes` of suite `StackSpec` succeeded")
    val consolidation = new ConsolidationUnderTest().consolidation
    SampleSuite.addRun(consolidation, ModuleName("core.test"), Seq(SampleSuite("StackSpec", Seq(SampleTest("pushes")))))

    And("Priya's evaluation of `scalatest/test` writes JSON output to `passed.json` with the filtering character `c`")
    (consolidation, OutputFile("-fJc", OutputCharacters(Set(OutputLetter.Json), filteringCharacters = Set(FilteringCharacter.SucceededTests)), passed))
  }

  Feature("Filtering characters of an output argument writing JSON output") {

    otherOutputs.foreach { other =>
      Scenario(s"The ${other.description} in another file keeps the test that `passed.json` omits") {
        val (consolidation, passedFile) = givenTheBackground()
        And(s"Priya's evaluation of `scalatest/test` writes ${other.description} to `${other.file}` with no filtering character")
        val otherFile = OutputFile(other.argument, OutputCharacters(Set(other.letter)), other.file)

        When("Priya's evaluation of `scalatest/test` writes its outputs")
        val targets = new RecordingOutputTargets
        val files = new ConsolidatedOutputFiles(Seq(passedFile, otherFile), targets.at, "\n", write => write)
        consolidation.end().write(files.writers)

        Then("`passed.json` should not show test `pushes`")
        testsNamedPushesIn(targets.written(passed)) shouldBe empty

        And(s"`${other.file}` should show test `pushes`")
        other.shouldShowTestPushes(targets.written(other.file))
      }
    }
  }
}
