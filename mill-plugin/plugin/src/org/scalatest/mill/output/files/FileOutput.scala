package org.scalatest.mill.output.files

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.output.{ProgressWriter, ResultWriter}

import scala.util.Try
import scala.util.control.NonFatal

/**
 * Everything that one `-f` writes to its file: progress output, a result, or progress output and then a result.
 *
 * The first error in writing progress does not stop the tests. This keeps the error, writes nothing more to the file, and
 * deletes the file as the evaluation ends.
 *
 * @param file         the file, which `progress` and `resultWriter` write to
 * @param progress     write the progress output, if the `-f` has it
 * @param resultWriter write the result, if the `-f` has one
 */
private[mill] final class FileOutput(file: FileWriter, progress: Option[ProgressWriter], resultWriter: Option[ResultWriter]) {

  private var progressError: Option[Throwable] = None

  /** Writes the progress output, if the `-f` has it. Throws an error only if `NonFatal` does not match it. */
  val progressWriter: Option[ProgressWriter] = progress.map(new ErrorKeepingWriter(_))

  /** Create the file now, so that it exists before the first progress is written. */
  def create(): Either[ScalatestCommandException, Unit] = file.create()

  /** Close and delete the file, but only where this created it. */
  def discard(): Unit = file.discard()

  /**
   * Write the result, if there is one, and close the file. Where either fails, or writing progress did, delete the file if it
   * is partly written.
   */
  def write(result: ConsolidatedTestResultState): Either[OutputFileFailure, Unit] = close(resultWriter.foreach(_(result)))

  /**
   * End the file after an evaluation in which no tests ran at all, without a result. An error in writing progress deletes the
   * file but is not reported, because the command already fails for its own reason.
   */
  def endWithoutResult(): Unit = close(())

  private def close(lastWrite: => Unit): Either[OutputFileFailure, Unit] =
    progressError
      .toLeft(())
      .flatMap { _ =>
        Try {
          lastWrite
          file.close()
        }.toEither
      }
      .left
      .map(cause => OutputFileFailure(file.path, cause, file.discard().left.toOption))

  private final class ErrorKeepingWriter(writer: ProgressWriter) extends ProgressWriter {

    def canWrite: Boolean = progressError.isEmpty && writer.canWrite

    def write(consolidation: ConsolidatedTestResultState): Unit = keepingError(writer.write(consolidation))

    def end(finalState: ConsolidatedTestResultState): Unit = keepingError(writer.end(finalState))

    def endWithoutResult(finalState: ConsolidatedTestResultState): Unit = keepingError(writer.endWithoutResult(finalState))

    private def keepingError(write: => Unit): Unit =
      if (progressError.isEmpty) {
        try {
          write
        } catch {
          case thrown: Throwable =>
            progressError = Some(thrown)
            if (!NonFatal(thrown)) throw thrown
        }
      }
  }
}
