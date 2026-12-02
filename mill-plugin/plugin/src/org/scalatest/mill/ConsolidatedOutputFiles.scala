package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.ConsolidatedWriter
import org.scalatest.consolidation.JsonWriter
import scala.collection.mutable

/**
 * The files that the `-fH` and `-fJ` among `outputFiles` name, which the test command deletes before any test starts
 * and writes once every run has ended.
 *
 * @param targetAt builds the target of a file from its path and the letter of the output it holds
 */
private[mill] final class ConsolidatedOutputFiles(
    outputFiles: Seq[OutputFile],
    targetAt: (Path, OutputLetter) => ConsolidatedOutputTarget,
    lineSeparator: String,
    aroundEachWrite: (=> Unit) => Unit
) {

  private val outputs: Seq[ConsolidatedOutputFiles.TargetAndCharacters] =
    outputFiles.flatMap(ConsolidatedOutputFiles.TargetAndCharacters.from(_, targetAt))

  // Needs no lock of its own: the ended consolidation calls every writer within one call to its `write`, which holds
  // the consolidation's lock.
  private val writeFailures: mutable.Map[ConsolidatedOutputTarget, OutputFileNotWritten] = mutable.Map.empty

  def delete(): Either[TestCommandFailure, Unit] =
    outputs.iterator.map(_.target.delete()).collectFirst { case Left(failure) => failure }.toLeft(())

  def writers: Seq[ConsolidatedWriter] =
    outputsOf(OutputLetter.HumanReadable).map(humanReadableWriter) ++ outputsOf(OutputLetter.Json).map(jsonWriter)

  private def humanReadableWriter(humanReadable: ConsolidatedOutputFiles.TargetAndCharacters): ConsolidatedWriter =
    root => writeRecordingFailure(humanReadable.target, writeText => humanReadable.characters.humanReadableWriter(line => writeText(line + lineSeparator))(root))

  private def jsonWriter(json: ConsolidatedOutputFiles.TargetAndCharacters): ConsolidatedWriter =
    root => writeRecordingFailure(json.target, writeText => JsonWriter(writeText)(root))

  private def outputsOf(letter: OutputLetter): Seq[ConsolidatedOutputFiles.TargetAndCharacters] = outputs.filter(_.letter == letter)

  private def writeRecordingFailure(target: ConsolidatedOutputTarget, writeOutput: (String => Unit) => Unit): Unit =
    aroundEachWrite {
      target.write(writeOutput).left.foreach(failure => writeFailures(target) = failure)
    }

  def writeFailure: Option[TestCommandFailure] = {
    val failures = outputs.map(_.target).flatMap(writeFailures.get)
    Option.when(failures.nonEmpty)(TestCommandFailure.OutputFilesNotWritten(failures))
  }
}

private[mill] object ConsolidatedOutputFiles {

  private final case class TargetAndCharacters(target: ConsolidatedOutputTarget, letter: OutputLetter, characters: OutputCharacters)

  private object TargetAndCharacters {

    def from(outputFile: OutputFile, targetAt: (Path, OutputLetter) => ConsolidatedOutputTarget): Option[TargetAndCharacters] =
      writtenLetter(outputFile.characters).map(letter => TargetAndCharacters(targetAt(outputFile.path, letter), letter, outputFile.characters))

    private def writtenLetter(characters: OutputCharacters): Option[OutputLetter] =
      if (characters.writesJsonOutput)
        Some(OutputLetter.Json)
      else
        Option.when(characters.writesHumanReadableOutput)(OutputLetter.HumanReadable)
  }
}
