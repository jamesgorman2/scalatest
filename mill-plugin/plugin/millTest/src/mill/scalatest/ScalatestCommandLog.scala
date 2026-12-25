package mill.scalatest

import mill.api.Logger
import mill.api.SystemStreams

/** The log of the command `scalatest/test`, over the prompt and streams of Mill's console. */
final class ScalatestCommandLog(recordingPrompt: RecordingPrompt, val streams: SystemStreams = Logger.DummyLogger.streams) extends Logger {

  override private[mill] def logKey: Seq[String] = Seq("4")

  private[mill] def prompt: Logger.Prompt = recordingPrompt

  def info(s: String): Unit = ()

  def debug(s: String): Unit = ()

  def warn(s: String): Unit = ()

  def error(s: String): Unit = ()

  def ticker(s: String): Unit = ()
}
