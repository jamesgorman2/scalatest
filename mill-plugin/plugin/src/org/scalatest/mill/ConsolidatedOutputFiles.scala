package org.scalatest.mill

import org.scalatest.consolidation.HumanReadableOutput
import org.scalatest.consolidation.HumanReadableOutputSink
import org.scalatest.consolidation.JsonOutputSink
import scala.collection.mutable

/**
 * The files that the `-fH` and `-fJ` among `outputFiles` name, which the test command deletes before any test starts
 * and writes once every run has ended.
 */
private[mill] final class ConsolidatedOutputFiles(outputFiles: Seq[OutputFile], lineSeparator: String, aroundEachWrite: (=> Unit) => Unit) {

  private val files: Seq[ConsolidatedOutputFiles.FileAndCharacters] = outputFiles.flatMap(ConsolidatedOutputFiles.FileAndCharacters.from)

  // Needs no lock of its own: the consolidation calls every sink within one call to its `end`, which holds the
  // consolidation's lock.
  private val writeFailures: mutable.Map[ConsolidatedOutputFile, OutputFileNotWritten] = mutable.Map.empty

  def delete(): Either[TestCommandFailure, Unit] =
    files.iterator.map(_.file.delete()).collectFirst { case Left(failure) => failure }.toLeft(())

  def humanReadableSinks: Seq[HumanReadableOutputSink] =
    filesOf(OutputLetter.HumanReadable).map { humanReadable =>
      humanReadable.characters.humanReadableSink(output => writeRecordingFailure(humanReadable.file, linesEndedBySeparator(output)))
    }

  private def linesEndedBySeparator(output: HumanReadableOutput)(writeText: String => Unit): Unit =
    output.writeTo(line => writeText(line + lineSeparator))

  def jsonSinks: Seq[JsonOutputSink] =
    filesOf(OutputLetter.Json).map(json => json.characters.jsonSink(output => writeRecordingFailure(json.file, output.writeTo)))

  private def filesOf(letter: OutputLetter): Seq[ConsolidatedOutputFiles.FileAndCharacters] = files.filter(_.file.letter == letter)

  private def writeRecordingFailure(file: ConsolidatedOutputFile, writeOutput: (String => Unit) => Unit): Unit =
    aroundEachWrite {
      file.write(writeOutput).left.foreach(failure => writeFailures(file) = failure)
    }

  def writeFailure: Option[TestCommandFailure] = {
    val failures = files.map(_.file).flatMap(writeFailures.get)
    Option.when(failures.nonEmpty)(TestCommandFailure.OutputFilesNotWritten(failures))
  }
}

private[mill] object ConsolidatedOutputFiles {

  private final case class FileAndCharacters(file: ConsolidatedOutputFile, characters: OutputCharacters)

  private object FileAndCharacters {

    def from(outputFile: OutputFile): Option[FileAndCharacters] =
      writtenLetter(outputFile.characters).map(letter => FileAndCharacters(ConsolidatedOutputFile(outputFile.path, letter), outputFile.characters))

    private def writtenLetter(characters: OutputCharacters): Option[OutputLetter] =
      if (characters.writesJsonOutput)
        Some(OutputLetter.Json)
      else
        Option.when(characters.writesHumanReadableOutput)(OutputLetter.HumanReadable)
  }
}
