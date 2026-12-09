package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.ConsolidatedWriter
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.OutputFormatting
import org.scalatest.matchers.should
import org.scalatest.mill.OutputLetter.HumanReadable
import org.scalatest.mill.OutputLetter.Json
import org.scalatest.mill.OutputLetter.Progress
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class ConsolidatedOutputFilesSpec extends AnyWordSpec with should.Matchers {

  private val lineSeparator: String = "\r\n"

  private val withoutColour: Set[OutputFormatting] = Set(OutputFormatting.WithoutColour)

  private val module: ModuleName = ModuleName("core.test")

  private val tests: Path = Path.of("tests.txt")
  private val report: Path = Path.of("report.json")
  private val progress: Path = Path.of("progress.txt")

  private def outputFile(
      argument: String,
      letters: Set[OutputLetter],
      path: Path,
      outputFormattings: Set[OutputFormatting] = Set.empty
  ): OutputFile =
    OutputFile(argument, OutputCharacters(letters, outputFormattings), path)

  private def filesOf(targets: RecordingOutputTargets, outputFiles: OutputFile*): ConsolidatedOutputFiles =
    new ConsolidatedOutputFiles(outputFiles, targets.at, lineSeparator, write => write)

  private def consolidate(into: ConsolidatedOutputFiles, alsoInto: Seq[ConsolidatedWriter] = Seq.empty): Unit = {
    val consolidation = new ConsolidationUnderTest().consolidation
    consolidation.addModuleFailure(module, "the module failed to compile")
    consolidation.end().write(alsoInto ++ into.writers)
  }

  private def humanReadableLines(outputFormattings: Set[OutputFormatting]): (HumanReadableWriter, mutable.Buffer[String]) = {
    val lines = mutable.Buffer.empty[String]
    (HumanReadableWriter(line => lines += line, outputFormattings), lines)
  }

  "The consolidated output files" when {
    "deleted" should {
      "delete the file of each -fH and -fJ, and keep the file of an -fP" in {
        val targets = new RecordingOutputTargets
        val files = filesOf(
          targets,
          outputFile("-fH", Set(HumanReadable), tests),
          outputFile("-fJ", Set(Json), report),
          outputFile("-fP", Set(Progress), progress)
        )

        files.delete() shouldBe Right(())
        targets.deleted shouldBe Seq(tests, report)
      }

      "delete the file of an -fHP as an -fH file" in {
        val both = Path.of("both.txt")
        val targets = new RecordingOutputTargets
        filesOf(targets, outputFile("-fHP", Set(HumanReadable, Progress), both)).delete() shouldBe Right(())
        targets.deleted shouldBe Seq(both)
      }

      "fail on the first that cannot be deleted, naming it, and delete none after it" in {
        val targets = new RecordingOutputTargets(undeletable = Set(tests))
        val files = filesOf(targets, outputFile("-fH", Set(HumanReadable), tests), outputFile("-fJ", Set(Json), report))

        files.delete() shouldBe Left(TestCommandFailure.OutputPathIsFolder(ConsolidatedOutputFile(tests, HumanReadable)))
        targets.deleted shouldBe empty
      }
    }

    "written" should {
      "write to an -fH file the human-readable output its characters give, each line ended by the line separator" in {
        val uncoloured = Path.of("uncoloured.txt")
        val targets = new RecordingOutputTargets
        val (uncolouredWriter, uncolouredLines) = humanReadableLines(withoutColour)
        val files = filesOf(targets, outputFile("-fHw", Set(HumanReadable), uncoloured, withoutColour))

        consolidate(into = files, alsoInto = Seq(uncolouredWriter))

        targets.written(uncoloured) shouldBe uncolouredLines.map(_ + lineSeparator).mkString
      }

      "write each file within its own call of the wrapper it was given" in {
        val targets = new RecordingOutputTargets
        var writtenAroundWrites = Vector.empty[(Boolean, Boolean)]
        def writtenSoFar: (Boolean, Boolean) = (targets.written.contains(tests), targets.written.contains(report))
        val files = new ConsolidatedOutputFiles(
          Seq(outputFile("-fH", Set(HumanReadable), tests), outputFile("-fJ", Set(Json), report)),
          targets.at,
          lineSeparator,
          write => {
            val writtenBefore = writtenSoFar
            write
            writtenAroundWrites = writtenAroundWrites :+ writtenBefore :+ writtenSoFar
          }
        )

        consolidate(into = files)

        writtenAroundWrites shouldBe Vector((false, false), (true, false), (true, false), (true, true))
      }

      "write nothing to an -fP file" in {
        val targets = new RecordingOutputTargets
        val files = filesOf(targets, outputFile("-fP", Set(Progress), progress))

        files.writers shouldBe empty
      }

      "report no failure where every file is written" in {
        val files = filesOf(new RecordingOutputTargets, outputFile("-fH", Set(HumanReadable), tests), outputFile("-fJ", Set(Json), report))
        consolidate(into = files)
        files.writeFailure shouldBe None
      }

      "name only the file that cannot be written, not one that is written" in {
        val files = filesOf(
          new RecordingOutputTargets(unwritable = Set(tests)),
          outputFile("-fH", Set(HumanReadable), tests),
          outputFile("-fJ", Set(Json), report)
        )

        consolidate(into = files)

        files.writeFailure.toSeq.flatMap {
          case TestCommandFailure.OutputFilesNotWritten(failures) => failures.map(_.file)
          case other => fail(s"expected the files not written, but got $other")
        } shouldBe Seq(ConsolidatedOutputFile(tests, HumanReadable))
      }

      "name each file that cannot be written, in the order given" in {
        val files = filesOf(
          new RecordingOutputTargets(unwritable = Set(report, tests)),
          outputFile("-fJ", Set(Json), report),
          outputFile("-fH", Set(HumanReadable), tests)
        )

        consolidate(into = files)

        files.writeFailure.toSeq.flatMap {
          case TestCommandFailure.OutputFilesNotWritten(failures) => failures.map(_.file)
          case other => fail(s"expected the files not written, but got $other")
        } shouldBe Seq(ConsolidatedOutputFile(report, Json), ConsolidatedOutputFile(tests, HumanReadable))
      }
    }
  }
}
