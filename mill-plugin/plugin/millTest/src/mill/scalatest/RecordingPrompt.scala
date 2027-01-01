package mill.scalatest

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import mill.api.Logger

final case class PrefixedLineCall(key: Seq[String], text: String, logToOut: Boolean)

final case class PromptLineCall(key: Seq[String], keySuffix: String, message: String)

final case class PromptDetailCall(key: Seq[String], detail: String)

final class RecordingPrompt(override val debugEnabled: Boolean = false) extends Logger.Prompt.NoOp {

  @volatile var prefixedLines: Vector[PrefixedLineCall] = Vector.empty

  @volatile var promptLines: Vector[PromptLineCall] = Vector.empty

  @volatile var promptDetails: Vector[PromptDetailCall] = Vector.empty

  @volatile var headers: Vector[String] = Vector.empty

  /** Called each time a line is set, before the caller of `setPromptLine` continues. */
  @volatile var onPromptLine: () => Unit = () => ()

  override private[mill] def logPrefixedLine(key: Seq[String], logMsg: ByteArrayOutputStream, logToOut: Boolean): Unit =
    prefixedLines :+= PrefixedLineCall(key, logMsg.toString(StandardCharsets.UTF_8), logToOut)

  override private[mill] def setPromptLine(key: Seq[String], keySuffix: String, message: String): Unit = {
    promptLines :+= PromptLineCall(key, keySuffix, message)
    onPromptLine()
  }

  override private[mill] def setPromptDetail(key: Seq[String], s: String): Unit =
    promptDetails :+= PromptDetailCall(key, s)

  override private[mill] def setPromptHeaderPrefix(s: String): Unit =
    headers :+= s
}
