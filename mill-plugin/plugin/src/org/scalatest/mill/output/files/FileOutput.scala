package org.scalatest.mill.output.files

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.output.{ProgressWriter, ResultWriter}

import scala.util.control.NonFatal

/**
 * Everything that one `-f` writes to its file: progress output, a result, or progress output and then a result.
 *
 * This keeps the first error in writing either, and then writes nothing more to the file. `write` and `close` delete a file
 * whose error is kept. An error in writing progress does not stop the tests.
 *
 * @param file the file, which `unguardedProgressWriter` and `resultWriter` write to
 */
private[mill] final class FileOutput(
  file:                    FileWriter,
  unguardedProgressWriter: Option[ProgressWriter],
  resultWriter:            Option[ResultWriter],
) extends AutoCloseable {

  private var keptError: Option[Throwable] = None

  /** Writes the progress output, if the `-f` has it. Throws an error only if `NonFatal` does not match it. */
  val progressWriter: Option[ProgressWriter] = unguardedProgressWriter.map(new ErrorKeepingWriter(_))

  def clear(): Either[ScalatestCommandException, Unit] = file.clear()

  /** Create the file now, so that it exists before the first progress is written. */
  def create(): Either[ScalatestCommandException, Unit] = file.create()

  /** Close and delete the file, but only where this created it. */
  def discard(): Unit = file.discard()

  /**
   * Write the result, if there is one, and close the file. Where either fails, or writing progress did, delete the file if it
   * is partly written. Throws an error only if `NonFatal` does not match it, and then `close` deletes the file.
   */
  def write(result: ConsolidatedTestResultState): Either[OutputFileFailure, Unit] = {
    keepingError {
      resultWriter.foreach(_(result))
      file.close()
    }
    keptError.toLeft(()).left.map(cause => OutputFileFailure(file.path, cause, file.discard().left.toOption))
  }

  /**
   * Close the file, and delete it if writing or closing it has failed. This does not report the failure: `write` does, and
   * where nothing called `write`, the command already fails for its own reason. Throws an error only if `NonFatal` does not
   * match it.
   */
  override def close(): Unit =
    try {
      keepingError(file.close())
    } finally {
      if (keptError.nonEmpty) file.discard()
    }

  private def keepingError(write: => Unit): Unit =
    if (keptError.isEmpty) {
      try {
        write
      } catch {
        case thrown: Throwable =>
          keptError = Some(thrown)
          if (!NonFatal(thrown)) throw thrown
      }
    }

  private final class ErrorKeepingWriter(writer: ProgressWriter) extends ProgressWriter {

    def canWrite: Boolean = keptError.isEmpty && writer.canWrite

    def write(consolidation: ConsolidatedTestResultState): Unit = keepingError(writer.write(consolidation))

    def end(finalState: ConsolidatedTestResultState): Unit = keepingError(writer.end(finalState))

    def endWithoutResult(finalState: ConsolidatedTestResultState): Unit = keepingError(writer.endWithoutResult(finalState))
  }
}

private[mill] object FileOutput {

  def untilFirstFailure(files: Seq[FileOutput])(
    step: FileOutput => Either[ScalatestCommandException, Unit]
  ): Either[ScalatestCommandException, Unit] =
    files.iterator.map(step).collectFirst { case Left(failure) => failure }.toLeft(())
}
