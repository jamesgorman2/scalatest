package org.scalatest.mill

import org.scalatest.Assertion
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.OutputFilter
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.arguments.ConsolidationArguments
import org.scalatest.mill.arguments.ConsolidationReporterArgument
import org.scalatest.mill.arguments.ConsolidationReporterArgument.HumanReadable
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Json
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.mill.output.files.FileWriter

@FilesystemTest
final class FilteringCharactersOfAnOutputArgumentWritingJsonOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val passed: String = "passed.json"

  private final case class OtherOutput(description: String, reporter: ConsolidationReporterArgument, file: String, shouldShowTestPushes: String => Assertion)

  private val otherOutputs: Seq[OtherOutput] = Seq(
    OtherOutput("JSON output", Json(Set.empty), "all.json", jsonShouldShowTestPushes),
    OtherOutput("human-readable output", HumanReadable(Set.empty, Set.empty), "tests.txt", humanReadableShouldShowTestPushes)
  )

  private def jsonShouldShowTestPushes(text: String): Assertion = testsNamedPushesIn(text) should not be empty

  private def testsNamedPushesIn(jsonText: String): Seq[JsonOutputNode] = JsonOutputRoot.read(jsonText).testNodesNamed("pushes")

  private def humanReadableShouldShowTestPushes(text: String): Assertion =
    HumanReadableLines.withoutColourOrIndent(text.linesIterator.toSeq) should contain("- pushes")

  private def givenTheBackground(): (ConsolidationUnderTest, ConsolidationArguments) = {
    Given("test `pushes` of suite `StackSpec` succeeded")
    val consolidation = new ConsolidationUnderTest
    val run = consolidation.module(ModuleName("core.test")).addRun(None)
    new SucceedingSuite("samples.StackSpec", Seq("pushes")).addTo(run)
    run.end()

    And("Priya's evaluation of `scalatest/test` writes JSON output to `passed.json` with the filtering character `c`")
    (consolidation, ConsolidationArguments().withFileOutput(Json(Set(OutputFilter.SucceededTests)), os.FilePath(passed)))
  }

  private def writeOutputs(consolidation: ConsolidationUnderTest, arguments: ConsolidationArguments, workspace: os.Path): Unit =
    arguments.writers(new RecordingWriter, progressLine = None, workspace, new SteppedTickScheduler, FileWriter.openNew) match {
      case Right((files, _, resultWriters)) =>
        try {
          resultWriters.write(consolidation.end())
        } finally {
          files.close()
        }
      case Left(failure) => fail(failure.message)
    }

  Feature("Filtering characters of an output argument writing JSON output") {

    otherOutputs.foreach { other =>
      Scenario(s"The ${other.description} in another file keeps the test that `passed.json` omits") {
        TemporaryFolder.within("filtering-characters") { workspace =>
          val (consolidation, passedArguments) = givenTheBackground()
          And(s"Priya's evaluation of `scalatest/test` writes ${other.description} to `${other.file}` with no filtering character")
          val arguments = passedArguments.withFileOutput(other.reporter, os.FilePath(other.file))

          When("Priya's evaluation of `scalatest/test` writes its outputs")
          writeOutputs(consolidation, arguments, workspace)

          Then("`passed.json` should not show test `pushes`")
          testsNamedPushesIn(os.read(workspace / passed)) shouldBe empty

          And(s"`${other.file}` should show test `pushes`")
          other.shouldShowTestPushes(os.read(workspace / other.file))
        }
      }
    }
  }
}
