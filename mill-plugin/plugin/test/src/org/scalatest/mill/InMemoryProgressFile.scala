package org.scalatest.mill

import java.io.BufferedWriter
import java.io.Writer as JavaWriter
import org.scalatest.consolidation.Writer
import org.scalatest.mill.output.CountsLines
import org.scalatest.mill.output.ProgressWriter
import org.scalatest.mill.output.TerseProgress
import org.scalatest.mill.output.files.FileOutput
import org.scalatest.mill.output.files.FileWriter
import scala.concurrent.duration.FiniteDuration

/** The output of an `-f` with progress output alone and without colour. Nothing is written on disk. */
private[mill] object InMemoryProgressFile {

  /** @param writer receives each line in place of the file */
  def writingCountsLinesTo(writer: Writer, interval: FiniteDuration, tickScheduler: SteppedTickScheduler): FileOutput =
    writtenBy(new CountsLines(writer, interval, () => tickScheduler.now, coloured = false, humanReadableOutputFollows = false))

  /** @param writer receives the characters in place of the file */
  def writingTerseProgressTo(writer: Writer): FileOutput =
    writtenBy(new TerseProgress(writer, coloured = false, humanReadableOutputFollows = false))

  private def writtenBy(progressWriter: ProgressWriter): FileOutput =
    new FileOutput(
      new FileWriter(os.pwd / "progress.txt", _ => new BufferedWriter(JavaWriter.nullWriter)),
      Some(progressWriter),
      resultWriter = None
    )
}
