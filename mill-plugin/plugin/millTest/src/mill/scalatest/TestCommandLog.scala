package mill.scalatest

import mill.api.Logger
import mill.api.SystemStreams

/** The test command's own log, `ctx.log`, over Mill's prompt. */
final class TestCommandLog(recordingPrompt: RecordingPrompt) extends Logger {

  def streams: SystemStreams = Logger.DummyLogger.streams

  override private[mill] def logKey: Seq[String] = Seq("4")

  private[mill] def prompt: Logger.Prompt = recordingPrompt

  def info(s: String): Unit = ()

  def debug(s: String): Unit = ()

  def warn(s: String): Unit = ()

  def error(s: String): Unit = ()

  def ticker(s: String): Unit = ()
}
