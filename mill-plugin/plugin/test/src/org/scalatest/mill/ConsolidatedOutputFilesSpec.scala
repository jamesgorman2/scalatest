package org.scalatest.mill

import java.nio.file.Files
import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.FilteringCharacter
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableOutputSink
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.OutputLetter.HumanReadable
import org.scalatest.mill.OutputLetter.Json
import org.scalatest.mill.OutputLetter.Progress
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class ConsolidatedOutputFilesSpec extends AnyWordSpec with should.Matchers {

  private val lineSeparator: String = "\r\n"

  private val withoutColour: Set[FormattingCharacter] = Set(FormattingCharacter.WithoutColour)

  private def withFolder[A](test: Path => A): A = TemporaryFolder.within("consolidated-output-files")(test)

  private def outputFile(
      argument: String,
      letters: Set[OutputLetter],
      path: Path,
      formatting: Set[FormattingCharacter] = Set.empty,
      filtering: Set[FilteringCharacter] = Set.empty
  ): OutputFile =
    OutputFile(argument, OutputCharacters(letters, formatting, filtering), path)

  private def filesOf(outputFiles: OutputFile*): ConsolidatedOutputFiles = new ConsolidatedOutputFiles(outputFiles, lineSeparator, write => write)

  private def consolidate(into: ConsolidatedOutputFiles, alsoInto: Seq[HumanReadableOutputSink] = Seq.empty): Unit = {
    val consolidation = Consolidation.start(alsoInto.toVector ++ into.humanReadableSinks, jsonSinks = into.jsonSinks)
    consolidation.addModuleFailure(ModuleName("core.test"), "the module failed to compile")
    consolidation.end()
  }

  private def humanReadableLines(formatting: Set[FormattingCharacter]): (HumanReadableOutputSink, mutable.Buffer[String]) = {
    val lines = mutable.Buffer.empty[String]
    (HumanReadableOutputSink(_.writeTo(line => lines += line), formatting), lines)
  }

  "The consolidated output files" when {
    "deleted" should {
      "delete the file of each -fH and -fJ, and keep the file of an -fP" in {
        withFolder { folder =>
          val tests = Files.writeString(folder.resolve("tests.txt"), "left over")
          val report = Files.writeString(folder.resolve("report.json"), "left over")
          val progress = Files.writeString(folder.resolve("progress.txt"), "left over")
          val files = filesOf(
            outputFile("-fH", Set(HumanReadable), tests),
            outputFile("-fJ", Set(Json), report),
            outputFile("-fP", Set(Progress), progress)
          )

          files.delete() shouldBe Right(())
          Seq(tests, report).filter(Files.exists(_)) shouldBe empty
          Files.readString(progress) shouldBe "left over"
        }
      }

      "delete the file of an -fHP as an -fH file" in {
        withFolder { folder =>
          val both = Files.writeString(folder.resolve("both.txt"), "left over")
          filesOf(outputFile("-fHP", Set(HumanReadable, Progress), both)).delete() shouldBe Right(())
          Files.exists(both) shouldBe false
        }
      }

      "fail on the first that cannot be deleted, naming it, and delete none after it" in {
        withFolder { folder =>
          val tests = Files.createDirectory(folder.resolve("tests.txt"))
          val report = Files.writeString(folder.resolve("report.json"), "left over")
          val files = filesOf(outputFile("-fH", Set(HumanReadable), tests), outputFile("-fJ", Set(Json), report))

          files.delete() shouldBe Left(TestCommandFailure.OutputPathIsFolder(ConsolidatedOutputFile(tests, HumanReadable)))
          Files.readString(report) shouldBe "left over"
        }
      }
    }

    "written" should {
      "write to each -fH file the human-readable output its characters give, each line ended by the line separator" in {
        withFolder { folder =>
          val coloured = folder.resolve("coloured.txt")
          val uncoloured = folder.resolve("uncoloured.txt")
          val (colouredSink, colouredLines) = humanReadableLines(Set.empty)
          val (uncolouredSink, uncolouredLines) = humanReadableLines(withoutColour)
          val files = filesOf(outputFile("-fH", Set(HumanReadable), coloured), outputFile("-fHw", Set(HumanReadable), uncoloured, withoutColour))

          consolidate(into = files, alsoInto = Seq(colouredSink, uncolouredSink))

          Files.readString(coloured) shouldBe colouredLines.map(_ + lineSeparator).mkString
          Files.readString(uncoloured) shouldBe uncolouredLines.map(_ + lineSeparator).mkString
          Files.readString(coloured) should not be Files.readString(uncoloured)
        }
      }

      "write the human-readable output to an -fHP file" in {
        withFolder { folder =>
          val both = folder.resolve("both.txt")
          val (sink, lines) = humanReadableLines(Set.empty)

          consolidate(into = filesOf(outputFile("-fHP", Set(HumanReadable, Progress), both)), alsoInto = Seq(sink))

          Files.readString(both) shouldBe lines.map(_ + lineSeparator).mkString
        }
      }

      "write the same JSON output to each -fJ file" in {
        withFolder { folder =>
          val report = folder.resolve("report.json")
          val other = folder.resolve("other.json")

          consolidate(into = filesOf(outputFile("-fJ", Set(Json), report), outputFile("-fJwd", Set(Json), other, FormattingCharacter.values.toSet)))

          Files.readString(report) should startWith("{")
          Files.readString(other) shouldBe Files.readString(report)
        }
      }

      "give each -fJ sink the filtering characters of its -fJ, in the order given" in {
        withFolder { folder =>
          val files = filesOf(
            outputFile("-fJ", Set(Json), folder.resolve("report.json")),
            outputFile("-fJc", Set(Json), folder.resolve("other.json"), filtering = Set(FilteringCharacter.SucceededTests))
          )

          files.jsonSinks.map(_.filteringCharacters) shouldBe Seq(Set.empty, Set(FilteringCharacter.SucceededTests))
        }
      }

      "write each file within its own call of the wrapper it was given" in {
        withFolder { folder =>
          val tests = folder.resolve("tests.txt")
          val report = folder.resolve("report.json")
          var existedAroundWrites = Vector.empty[(Boolean, Boolean)]
          val files = new ConsolidatedOutputFiles(
            Seq(outputFile("-fH", Set(HumanReadable), tests), outputFile("-fJ", Set(Json), report)),
            lineSeparator,
            write => {
              val existedBefore = (Files.exists(tests), Files.exists(report))
              write
              existedAroundWrites = existedAroundWrites :+ existedBefore :+ ((Files.exists(tests), Files.exists(report)))
            }
          )

          consolidate(into = files)

          existedAroundWrites shouldBe Vector((false, false), (true, false), (true, false), (true, true))
        }
      }

      "write nothing to an -fP file" in {
        withFolder { folder =>
          val progress = folder.resolve("progress.txt")
          val files = filesOf(outputFile("-fP", Set(Progress), progress))

          files.humanReadableSinks shouldBe empty
          files.jsonSinks shouldBe empty
          Files.exists(progress) shouldBe false
        }
      }

      "report no failure where every file is written" in {
        withFolder { folder =>
          val files = filesOf(outputFile("-fH", Set(HumanReadable), folder.resolve("tests.txt")), outputFile("-fJ", Set(Json), folder.resolve("report.json")))
          consolidate(into = files)
          files.writeFailure shouldBe None
        }
      }

      "write every other file where one cannot be written, and name the one that was not" in {
        withFolder { folder =>
          val blocker = Files.writeString(folder.resolve("reports"), "a file")
          val blocked = blocker.resolve("tests.txt")
          val report = folder.resolve("report.json")
          val other = folder.resolve("other.txt")
          val files = filesOf(
            outputFile("-fH", Set(HumanReadable), blocked),
            outputFile("-fJ", Set(Json), report),
            outputFile("-fH", Set(HumanReadable), other)
          )

          consolidate(into = files)

          Seq(report, other).filterNot(Files.exists(_)) shouldBe empty
          files.writeFailure should matchPattern {
            case Some(TestCommandFailure.OutputFilesNotWritten(Seq(OutputFileNotWritten(ConsolidatedOutputFile(`blocked`, HumanReadable), _, None)))) =>
          }
        }
      }

      "name each file that cannot be written, in the order given" in {
        withFolder { folder =>
          val blocker = Files.writeString(folder.resolve("reports"), "a file")
          val blockedReport = blocker.resolve("report.json")
          val blockedTests = blocker.resolve("tests.txt")
          val files = filesOf(outputFile("-fJ", Set(Json), blockedReport), outputFile("-fH", Set(HumanReadable), blockedTests))

          consolidate(into = files)

          files.writeFailure.toSeq.flatMap {
            case TestCommandFailure.OutputFilesNotWritten(failures) => failures.map(_.file)
            case other => fail(s"expected the files not written, but got $other")
          } shouldBe Seq(ConsolidatedOutputFile(blockedReport, Json), ConsolidatedOutputFile(blockedTests, HumanReadable))
        }
      }
    }
  }
}
