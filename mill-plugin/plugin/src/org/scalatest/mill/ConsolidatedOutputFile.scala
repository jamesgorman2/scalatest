package org.scalatest.mill

import java.io.Writer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import scala.util.Try
import scala.util.Using

/** The file an `-f` names, to which the test command writes the output `letter` selects. */
private[mill] final case class ConsolidatedOutputFile(path: Path, letter: OutputLetter) {

  def delete(): Either[TestCommandFailure, Unit] =
    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
      Left(TestCommandFailure.OutputPathIsFolder(path, letter))
    } else if (hasParentOtherThanFolder) {
      // A path whose parent is not a folder holds nothing to delete.
      Right(())
    } else {
      Try(Files.deleteIfExists(path)).toEither.left
        .map(cause => TestCommandFailure.OutputFileNotDeleted(path, letter, cause))
        .map(_ => ())
    }

  private def hasParentOtherThanFolder: Boolean =
    Option(path.getParent).exists(parent => !Files.isDirectory(parent))

  def write(writeOutput: (String => Unit) => Unit): Either[OutputFileNotWritten, Unit] =
    for {
      writer <- Try(opened()).toEither.left.map(cause => OutputFileNotWritten(path, letter, cause, None))
      _ <- Try(Using.resource(writer)(writer => writeOutput(text => writer.write(text)))).toEither.left
        .map(cause => OutputFileNotWritten(path, letter, cause, deletePartlyWrittenFile()))
    } yield ()

  private def opened(): Writer = {
    Option(path.getParent).foreach(parent => Files.createDirectories(parent))
    Files.newBufferedWriter(path, StandardCharsets.UTF_8)
  }

  private def deletePartlyWrittenFile(): Option[Throwable] =
    Try(Files.deleteIfExists(path)).failed.toOption

  def pathAndNamingArgument: String = s"$path, the file ${OutputArgumentKind.File.argumentWith(letter)} names"
}

private[mill] final case class OutputFileNotWritten(
    path: Path,
    letter: OutputLetter,
    cause: Throwable,
    partlyWrittenFileDeleteFailure: Option[Throwable]
) {

  def line: String =
    s"The test command cannot write its ${letter.output} to ${ConsolidatedOutputFile(path, letter).pathAndNamingArgument}: $cause" +
      partlyWrittenFileDeleteFailure.fold("")(deleteFailure => s"; it cannot delete the partly written file either: $deleteFailure")
}
