package mill.scalatest

import mill.api.Logger
import mill.api.SystemStreams

/** The log of the command `scalatest/test`, over `commandPrompt`. It drops what is written to its streams. */
final class ScalatestCommandLog(commandPrompt: Logger.Prompt) extends Logger {

  override private[mill] def logKey: Seq[String] = Seq("4")

  private[mill] def prompt: Logger.Prompt = commandPrompt

  def streams: SystemStreams = Logger.DummyLogger.streams

  def info(s: String): Unit = ()

  def debug(s: String): Unit = ()

  def warn(s: String): Unit = ()

  def error(s: String): Unit = ()

  def ticker(s: String): Unit = ()
}
