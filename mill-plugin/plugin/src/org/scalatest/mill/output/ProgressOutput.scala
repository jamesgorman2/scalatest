package org.scalatest.mill.output

import org.scalatest.consolidation.testresults.state.{ConsolidatedTestResultState, ConsolidatedTestResultStateBuilder}
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.output.files.FileOutput

import scala.concurrent.duration.{DurationInt, FiniteDuration}

/**
 * Writes the progress of one evaluation of `scalatest/test` to every output that has progress output. While the tests run,
 * each tick checks which outputs can be written to. If there are any, it reads the consolidation and writes any change to
 * them.
 *
 * Its lock comes before every other lock that `scalatest/test` takes. Never call it from code that holds another one.
 *
 * @param files        the file of each `-f`, with or without progress output
 * @param otherWriters write to the outputs that are not files. The files are written first, so that an error in one of these
 *                     writers does not stop the files from getting the same progress.
 * @param progressLine the progress line, if Mill can redraw the console. `close` removes it, because an error that escapes
 *                     from the tests stops the line's own writer from ending.
 */
private[mill] final class ProgressOutput(
  files:         Seq[FileOutput],
  otherWriters:  Seq[ProgressWriter],
  progressLine:  Option[ProgressLine],
  tickScheduler: TickScheduler,
) extends AutoCloseable {

  private val progressFiles: Seq[FileOutput] = files.filter(_.progressWriter.nonEmpty)

  private val writers: Seq[ProgressWriter] = progressFiles.flatMap(_.progressWriter) ++ otherWriters

  private var stopTicks: Option[() => Unit] = None

  private var isOver: Boolean = false

  private var keptError: Option[Throwable] = None

  /**
   * Creates every file that has progress output, and then starts progress output. Call this after the module selectors have
   * resolved and before any test starts. If this fails or throws, it first tries to delete every file that it created.
   *
   * @return a failure where a file cannot be created. No progress is then written.
   */
  def start(consolidation: ConsolidatedTestResultStateBuilder): Either[ScalatestCommandException, Unit] =
    synchronized {
      try {
        FileOutput.untilFirstFailure(progressFiles)(_.create()).map { _ =>
          if (writers.nonEmpty) {
            writers.foreach(_.write(consolidation.state))
            stopTicks = Some(tickScheduler.start(ProgressOutput.shortestGap)(() => tick(consolidation)))
          }
        }
      } finally {
        if (stopTicks.isEmpty) progressFiles.foreach(_.discard())
      }
    }

  /** Ends the output after an evaluation that has a result. Does nothing if progress output never started. */
  def end(finalState: ConsolidatedTestResultState): Unit = endEachWriter(_.end(finalState))

  /** Ends the output after an evaluation in which no tests ran at all. Does nothing if progress output never started. */
  def endWithoutResult(finalState: ConsolidatedTestResultState): Unit = endEachWriter(_.endWithoutResult(finalState))

  /** Throws the first error thrown in a tick or at a writer's end, if there is one. */
  def throwKeptError(): Unit = synchronized(keptError).foreach(throw _)

  override def close(): Unit =
    synchronized {
      stop()
      progressLine.foreach(_.remove())
    }

  private def endEachWriter(end: ProgressWriter => Unit): Unit =
    synchronized {
      stop()
      if (stopTicks.nonEmpty) writers.foreach(writer => keepingError(end(writer)))
    }

  private def stop(): Unit = {
    isOver = true
    stopTicks.foreach(_())
  }

  /**
   * Returns the gap before the next tick, or `None` if no tick follows. A slower tick gives a longer gap, so that the
   * consolidation's lock is free most of the time.
   */
  private def tick(consolidation: ConsolidatedTestResultStateBuilder): Option[FiniteDuration] =
    synchronized {
      if (isOver) {
        None
      } else {
        keepingError {
          val startedAt = tickScheduler.now
          look(consolidation)
          ((tickScheduler.now - startedAt) * ProgressOutput.gapToLookRatio).max(ProgressOutput.shortestGap)
        }
      }
    }

  private def look(consolidation: ConsolidatedTestResultStateBuilder): Unit = {
    val readyWriters = writers.filter(_.canWrite)
    if (readyWriters.nonEmpty) {
      val state = consolidation.state
      // Once the consolidation has ended, only `end` and `endWithoutResult` know what each output still needs.
      if (!state.complete) readyWriters.foreach(_.write(state))
    }
  }

  /** Keeps an error of any type, so that the other outputs are still written before the command throws it. */
  private def keepingError[A](body: => A): Option[A] =
    try {
      Some(body)
    } catch {
      case thrown: Throwable =>
        keptError = keptError.orElse(Some(thrown))
        None
    }
}

private[mill] object ProgressOutput {

  val shortestGap: FiniteDuration = 100.millis

  private val gapToLookRatio: Long = 3
}
