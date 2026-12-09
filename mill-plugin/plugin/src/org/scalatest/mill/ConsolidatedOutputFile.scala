package org.scalatest.mill

import java.io.Writer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import scala.util.Try
import scala.util.Using

private[mill] final case class ConsolidatedOutputFile(path: Path, letter: OutputLetter) extends ConsolidatedOutputTarget {

  def delete(): Either[TestCommandFailure, Unit] =
    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
      Left(TestCommandFailure.OutputPathIsFolder(this))
    } else if (hasParentOtherThanFolder) {
      // A path whose parent is not a folder does not hold anything to delete.
      Right(())
    } else {
      Try(Files.deleteIfExists(path)).toEither.left
        .map(cause => TestCommandFailure.OutputFileNotDeleted(this, cause))
        .map(_ => ())
    }

  private def hasParentOtherThanFolder: Boolean =
    Option(path.getParent).exists(parent => !Files.isDirectory(parent))

  def write(writeOutput: (String => Unit) => Unit): Either[OutputFileNotWritten, Unit] =
    for {
      writer <- Try(opened()).toEither.left.map(cause => OutputFileNotWritten(this, cause, None))
      _ <- Try(Using.resource(writer)(writer => writeOutput(text => writer.write(text)))).toEither.left
        .map(cause => OutputFileNotWritten(this, cause, deletePartlyWrittenFile()))
    } yield ()

  // The file was deleted before any test started, so it is created new rather than opened. Otherwise a symbolic link
  // put at the path since, as can happen in a shared folder, would be written through.
  private def opened(): Writer = {
    Option(path.getParent).foreach(parent => Files.createDirectories(parent))
    Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
  }

  private def deletePartlyWrittenFile(): Option[Throwable] =
    Try(Files.deleteIfExists(path)).failed.toOption
}

private[mill] final case class OutputFileNotWritten(
    file: ConsolidatedOutputFile,
    cause: Throwable,
    partlyWrittenFileDeleteFailure: Option[Throwable]
)
