package org.scalatest.mill

import java.io.BufferedWriter
import java.io.Writer as JavaWriter
import org.scalatest.consolidation.Writer
import org.scalatest.mill.output.CountsLines
import org.scalatest.mill.output.files.FileOutput
import org.scalatest.mill.output.files.FileWriter
import scala.concurrent.duration.FiniteDuration

/** The output of an `-fPw`, without a file on disk. */
private[mill] object InMemoryProgressFile {

  /** @param writer receives each line in place of the file */
  def writingTo(writer: Writer, interval: FiniteDuration, tickScheduler: SteppedTickScheduler): FileOutput =
    new FileOutput(
      new FileWriter(os.pwd / "progress.txt", _ => new BufferedWriter(JavaWriter.nullWriter)),
      Some(new CountsLines(writer, interval, () => tickScheduler.now, coloured = false, humanReadableOutputFollows = false)),
      resultWriter = None
    )
}
