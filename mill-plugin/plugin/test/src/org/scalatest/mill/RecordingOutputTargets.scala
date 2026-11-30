package org.scalatest.mill

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.Path
import scala.collection.mutable

/**
 * Builds in-memory consolidated output targets, and records each delete and each output written through them.
 *
 * @param undeletable the paths whose target fails to delete, as a folder at the path does
 * @param withoutDeletePermission whether a path's target fails to delete, as a file the test command has no permission
 *   to delete does, checked at each delete
 */
private[mill] final class RecordingOutputTargets(
    undeletable: Set[Path] = Set.empty,
    withoutDeletePermission: Path => Boolean = _ => false,
    unwritable: Set[Path] = Set.empty
) {

  private val deletedPaths: mutable.Buffer[Path] = mutable.Buffer.empty
  private val writtenOutputs: mutable.Map[Path, String] = mutable.Map.empty

  def at(path: Path, letter: OutputLetter): ConsolidatedOutputTarget = new Target(path, letter)

  /** The paths deleted, in the order they were deleted. */
  def deleted: Seq[Path] = deletedPaths.toSeq

  def written: Map[Path, String] = writtenOutputs.toMap

  private final class Target(path: Path, letter: OutputLetter) extends ConsolidatedOutputTarget {

    def delete(): Either[TestCommandFailure, Unit] =
      if (undeletable.contains(path))
        Left(TestCommandFailure.OutputPathIsFolder(ConsolidatedOutputFile(path, letter)))
      else if (withoutDeletePermission(path))
        Left(TestCommandFailure.OutputFileNotDeleted(ConsolidatedOutputFile(path, letter), new AccessDeniedException(path.toString)))
      else {
        deletedPaths += path
        Right(())
      }

    def write(writeOutput: (String => Unit) => Unit): Either[OutputFileNotWritten, Unit] =
      if (unwritable.contains(path))
        Left(OutputFileNotWritten(ConsolidatedOutputFile(path, letter), new IOException(s"$path cannot be written"), None))
      else {
        val output = new StringBuilder
        writeOutput(text => output ++= text)
        writtenOutputs(path) = output.toString
        Right(())
      }
  }
}
