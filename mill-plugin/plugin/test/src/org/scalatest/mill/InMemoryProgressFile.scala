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

/**
 * The output of an `-f` that has only progress output, without colour. The given `writer` receives the text in place of a
 * file.
 */
private[mill] object InMemoryProgressFile {

  def writingCountsLinesTo(writer: Writer, interval: FiniteDuration, tickScheduler: SteppedTickScheduler): FileOutput =
    writtenBy(new CountsLines(writer, interval, () => tickScheduler.now, coloured = false, humanReadableOutputFollows = false))

  def writingTerseProgressTo(writer: Writer): FileOutput =
    writtenBy(new TerseProgress(writer, coloured = false, humanReadableOutputFollows = false))

  private def writtenBy(progressWriter: ProgressWriter): FileOutput =
    new FileOutput(
      new FileWriter(os.pwd / "progress.txt", _ => new BufferedWriter(JavaWriter.nullWriter)),
      Some(progressWriter),
      resultWriter = None
    )
}
