package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import mill.api.Logger
import mill.api.SystemStreams
import mill.scalatest.RecordingPrompt
import mill.scalatest.ScalatestCommandLog

/** What Mill's console shows of the writes made through its prompt and its streams. */
private[mill] final class MillsConsole(debugOutput: Boolean = false) {

  private val prompt = new RecordingPrompt(debugOutput)

  private val stdout = new ByteArrayOutputStream

  private val stderr = new ByteArrayOutputStream

  val streams: SystemStreams = new SystemStreams(
    new PrintStream(stdout, true, StandardCharsets.UTF_8),
    new PrintStream(stderr, true, StandardCharsets.UTF_8),
    InputStream.nullInputStream()
  )

  /** The log of `scalatest/test`. */
  val log: Logger = new ScalatestCommandLog(prompt, streams)

  def stdoutLines: Seq[String] = linesOf(stdout)

  def stderrLines: Seq[String] = linesOf(stderr)

  def lines: Seq[String] = prompt.prefixedLines.flatMap(_.text.linesIterator) ++ stdoutLines ++ stderrLines

  private def linesOf(stream: ByteArrayOutputStream): Seq[String] = stream.toString(StandardCharsets.UTF_8).linesIterator.toSeq
}
