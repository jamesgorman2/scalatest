package org.scalatest.mill

import java.util.concurrent.CompletableFuture
import mill.api.SystemStreams
import mill.api.SystemStreamsUtils

/**
 * A compile that Mill runs for another goal of the `mill` command line. It runs on a thread that `scalatest/test` did
 * not start, with Mill's streams bound, as Mill's executor runs a task.
 */
private[mill] final class CompileOnTheSameCommandLine {

  private val linesToWrite = new CompletableFuture[(Seq[String], SystemStreams)]

  private val thread = new Thread(() => {
    val (lines, millsStreams) = linesToWrite.get()
    SystemStreamsUtils.withStreams(millsStreams)(lines.foreach(line => System.out.println(line)))
  })

  thread.setDaemon(true)
  thread.start()

  def writes(lines: Seq[String], millsStreams: SystemStreams): Unit = {
    linesToWrite.complete((lines, millsStreams))
    thread.join()
  }
}
