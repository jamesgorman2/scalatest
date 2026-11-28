package org.scalatest.mill

import org.scalatest.consolidation.HumanReadableOutput
import org.scalatest.consolidation.HumanReadableOutputSink
import org.scalatest.consolidation.JsonOutput
import scala.collection.mutable

/**
 * The files that the `-fH` and `-fJ` among `outputFiles` name, which the test command deletes before any test starts
 * and writes once every run has ended.
 *
 * @param lineSeparator ends each line of the human-readable output in a file
 */
private[mill] final class ConsolidatedOutputFiles(outputFiles: Seq[OutputFile], lineSeparator: String) {

  private val files: Seq[ConsolidatedOutputFiles.FileAndCharacters] = outputFiles.flatMap(ConsolidatedOutputFiles.FileAndCharacters.from)

  // Needs no lock of its own: the consolidation calls every sink within one call to its `end`, which holds the
  // consolidation's lock.
  private val writeFailures: mutable.Map[ConsolidatedOutputFile, OutputFileNotWritten] = mutable.Map.empty

  /** Deletes each file in the order its `-f` was given, and stops at the first that cannot be deleted. */
  def delete(): Either[TestCommandFailure, Unit] =
    files.foldLeft[Either[TestCommandFailure, Unit]](Right(()))((deleted, next) => deleted.flatMap(_ => next.file.delete()))

  /** A sink for each `-fH`, in the order its `-f` was given, that formats and filters with that argument's characters. */
  def humanReadableSinks: Seq[HumanReadableOutputSink] =
    files.filter(_.file.letter == OutputLetter.HumanReadable).map { humanReadable =>
      humanReadable.characters.humanReadableSink(output => writeRecordingFailure(humanReadable.file, writerOfLines(output)))
    }

  private def writerOfLines(output: HumanReadableOutput): (String => Unit) => Unit =
    writeText => output.writeTo(line => writeText(line + lineSeparator))

  /** One sink that writes the JSON output to the file of every `-fJ`, or `None` when no `-fJ` is given. */
  def jsonSink: Option[JsonOutput => Unit] = {
    val jsonFiles = files.map(_.file).filter(_.letter == OutputLetter.Json)
    Option.when(jsonFiles.nonEmpty)(output => jsonFiles.foreach(file => writeRecordingFailure(file, output.writeTo)))
  }

  private def writeRecordingFailure(file: ConsolidatedOutputFile, writeOutput: (String => Unit) => Unit): Unit =
    file.write(writeOutput).left.foreach(failure => writeFailures(file) = failure)

  /** Once the sinks have written, names each file that could not be written, in the order its `-f` was given. */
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
