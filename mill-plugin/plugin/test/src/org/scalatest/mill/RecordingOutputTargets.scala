package org.scalatest.mill

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.Path
import scala.collection.mutable

/**
 * Builds in-memory consolidated output targets, and records each delete and each output written through them. Each
 * parameter is checked at each delete or write, so it can answer from what the test has set up by then.
 *
 * @param undeletable whether a path's target fails to delete, as a folder at the path does
 * @param withoutDeletePermission whether a path's target fails to delete, as a file the test command has no permission
 *   to delete does
 * @param unwritable whether a path's target fails to write, as a path inside a regular file does
 */
private[mill] final class RecordingOutputTargets(
    undeletable: Path => Boolean = _ => false,
    withoutDeletePermission: Path => Boolean = _ => false,
    unwritable: Path => Boolean = _ => false
) {

  private val deletedPaths: mutable.Buffer[Path] = mutable.Buffer.empty
  private val writtenOutputs: mutable.Map[Path, String] = mutable.Map.empty

  def at(path: Path, letter: OutputLetter): ConsolidatedOutputTarget = new Target(path, letter)

  /** The paths deleted, in the order they were deleted. */
  def deleted: Seq[Path] = deletedPaths.toSeq

  def written: Map[Path, String] = writtenOutputs.toMap

  /** Forgets the output written to the path, as where something other than the test command deletes it. */
  def removeWritten(path: Path): Unit = writtenOutputs -= path

  private final class Target(path: Path, letter: OutputLetter) extends ConsolidatedOutputTarget {

    def delete(): Either[TestCommandFailure, Unit] =
      if (undeletable(path))
        Left(TestCommandFailure.OutputPathIsFolder(ConsolidatedOutputFile(path, letter)))
      else if (withoutDeletePermission(path))
        Left(TestCommandFailure.OutputFileNotDeleted(ConsolidatedOutputFile(path, letter), new AccessDeniedException(path.toString)))
      else {
        deletedPaths += path
        Right(())
      }

    def write(writeOutput: (String => Unit) => Unit): Either[OutputFileNotWritten, Unit] =
      if (unwritable(path))
        Left(OutputFileNotWritten(ConsolidatedOutputFile(path, letter), new IOException(s"$path cannot be written"), None))
      else {
        val output = new StringBuilder
        writeOutput(text => output ++= text)
        writtenOutputs(path) = output.toString
        Right(())
      }
  }
}
