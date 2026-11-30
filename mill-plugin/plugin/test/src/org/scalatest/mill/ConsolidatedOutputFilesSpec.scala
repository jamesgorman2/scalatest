package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidatedWriter
import org.scalatest.consolidation.FilteringCharacter
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.matchers.should
import org.scalatest.mill.OutputLetter.HumanReadable
import org.scalatest.mill.OutputLetter.Json
import org.scalatest.mill.OutputLetter.Progress
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class ConsolidatedOutputFilesSpec extends AnyWordSpec with should.Matchers {

  private val lineSeparator: String = "\r\n"

  private val withoutColour: Set[FormattingCharacter] = Set(FormattingCharacter.WithoutColour)

  private val module: ModuleName = ModuleName("core.test")

  private val tests: Path = Path.of("tests.txt")
  private val report: Path = Path.of("report.json")
  private val progress: Path = Path.of("progress.txt")

  private def outputFile(
      argument: String,
      letters: Set[OutputLetter],
      path: Path,
      formatting: Set[FormattingCharacter] = Set.empty,
      filtering: Set[FilteringCharacter] = Set.empty
  ): OutputFile =
    OutputFile(argument, OutputCharacters(letters, formatting, filtering), path)

  private def filesOf(targets: RecordingOutputTargets, outputFiles: OutputFile*): ConsolidatedOutputFiles =
    new ConsolidatedOutputFiles(outputFiles, targets.targetAt, lineSeparator, write => write)

  private def consolidate(into: ConsolidatedOutputFiles, alsoInto: Seq[ConsolidatedWriter] = Seq.empty): Unit =
    consolidateAfter(_.addModuleFailure(module, "the module failed to compile"), into, alsoInto)

  private def consolidateAfter(add: Consolidation => Unit, into: ConsolidatedOutputFiles, alsoInto: Seq[ConsolidatedWriter] = Seq.empty): Unit = {
    val consolidation = new ConsolidationUnderTest().consolidation
    add(consolidation)
    consolidation.end()
    consolidation.write(alsoInto ++ into.writers)
  }

  private def addRunWithSucceededTest(consolidation: Consolidation): Unit = {
    val suite = """[{"suiteId":"samples.Alpha1","index":0}]"""
    val test = """[{"suiteId":"samples.Alpha1","index":0},{"test":"adds"}]"""
    val eventLog = Seq(
      EventLogs.runStarted,
      s"""{"item":"structure","nodes":[{"id":$suite,"kind":"suite","name":"Alpha1","suiteId":"samples.Alpha1","className":"samples.Alpha1"},""" +
        s"""{"id":$test,"kind":"test","parent":$suite,"position":0,"name":"adds","label":"- adds"}]}""",
      s"""{"item":"event","node":$suite,"executions":[1],"event":"SuiteStarting","threadName":"main","timeStamp":1}""",
      s"""{"item":"event","node":$test,"executions":[1,1],"event":"TestStarting","threadName":"main","timeStamp":2}""",
      s"""{"item":"event","node":$test,"executions":[1,1],"event":"TestSucceeded","threadName":"main","timeStamp":3}""",
      s"""{"item":"event","node":$suite,"executions":[1],"event":"SuiteCompleted","threadName":"main","timeStamp":4}""",
      EventLogs.runEndedCompleted
    )
    consolidation.addRun(module)(feed => eventLog.foreach(line => feed.add(RunEvent.decode(line))))
  }

  private def humanReadableLines(formatting: Set[FormattingCharacter]): (HumanReadableWriter, mutable.Buffer[String]) = {
    val lines = mutable.Buffer.empty[String]
    (HumanReadableWriter(line => lines += line, formatting), lines)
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
      "write to each -fH file the human-readable output its characters give, each line ended by the line separator" in {
        val coloured = Path.of("coloured.txt")
        val uncoloured = Path.of("uncoloured.txt")
        val targets = new RecordingOutputTargets
        val (colouredWriter, colouredLines) = humanReadableLines(Set.empty)
        val (uncolouredWriter, uncolouredLines) = humanReadableLines(withoutColour)
        val files = filesOf(targets, outputFile("-fH", Set(HumanReadable), coloured), outputFile("-fHw", Set(HumanReadable), uncoloured, withoutColour))

        consolidate(into = files, alsoInto = Seq(colouredWriter, uncolouredWriter))

        targets.written(coloured) shouldBe colouredLines.map(_ + lineSeparator).mkString
        targets.written(uncoloured) shouldBe uncolouredLines.map(_ + lineSeparator).mkString
        targets.written(coloured) should not be targets.written(uncoloured)
      }

      "write the human-readable output to an -fHP file" in {
        val both = Path.of("both.txt")
        val targets = new RecordingOutputTargets
        val (writer, lines) = humanReadableLines(Set.empty)

        consolidate(into = filesOf(targets, outputFile("-fHP", Set(HumanReadable, Progress), both)), alsoInto = Seq(writer))

        targets.written(both) shouldBe lines.map(_ + lineSeparator).mkString
      }

      "write the same JSON output to each -fJ file" in {
        val other = Path.of("other.json")
        val targets = new RecordingOutputTargets

        consolidate(into = filesOf(targets, outputFile("-fJ", Set(Json), report), outputFile("-fJwd", Set(Json), other, FormattingCharacter.values.toSet)))

        targets.written(report) should startWith("{")
        targets.written(other) shouldBe targets.written(report)
      }

      "write to an -fJ file with a filtering character the same JSON output as to an -fJ file without one" in {
        val filtered = Path.of("filtered.json")
        val targets = new RecordingOutputTargets
        val files = filesOf(
          targets,
          outputFile("-fJ", Set(Json), report),
          outputFile("-fJc", Set(Json), filtered, filtering = Set(FilteringCharacter.SucceededTests))
        )

        consolidateAfter(addRunWithSucceededTest, into = files)

        targets.written(filtered) shouldBe targets.written(report)
      }

      "write each file within its own call of the wrapper it was given" in {
        val targets = new RecordingOutputTargets
        var existedAroundWrites = Vector.empty[(Boolean, Boolean)]
        def writtenSoFar: (Boolean, Boolean) = (targets.written.contains(tests), targets.written.contains(report))
        val files = new ConsolidatedOutputFiles(
          Seq(outputFile("-fH", Set(HumanReadable), tests), outputFile("-fJ", Set(Json), report)),
          targets.targetAt,
          lineSeparator,
          write => {
            val existedBefore = writtenSoFar
            write
            existedAroundWrites = existedAroundWrites :+ existedBefore :+ writtenSoFar
          }
        )

        consolidate(into = files)

        existedAroundWrites shouldBe Vector((false, false), (true, false), (true, false), (true, true))
      }

      "write nothing to an -fP file" in {
        val targets = new RecordingOutputTargets
        val files = filesOf(targets, outputFile("-fP", Set(Progress), progress))

        files.writers shouldBe empty
        targets.written shouldBe empty
      }

      "report no failure where every file is written" in {
        val files = filesOf(new RecordingOutputTargets, outputFile("-fH", Set(HumanReadable), tests), outputFile("-fJ", Set(Json), report))
        consolidate(into = files)
        files.writeFailure shouldBe None
      }

      "write every other file where one cannot be written, and name the one that was not" in {
        val blocked = Path.of("blocked.txt")
        val other = Path.of("other.txt")
        val targets = new RecordingOutputTargets(unwritable = Set(blocked))
        val files = filesOf(
          targets,
          outputFile("-fH", Set(HumanReadable), blocked),
          outputFile("-fJ", Set(Json), report),
          outputFile("-fH", Set(HumanReadable), other)
        )

        consolidate(into = files)

        Seq(report, other).filterNot(targets.written.contains) shouldBe empty
        files.writeFailure should matchPattern {
          case Some(TestCommandFailure.OutputFilesNotWritten(Seq(OutputFileNotWritten(ConsolidatedOutputFile(`blocked`, HumanReadable), _, None)))) =>
        }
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
