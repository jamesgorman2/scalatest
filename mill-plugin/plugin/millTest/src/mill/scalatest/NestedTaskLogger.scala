package mill.scalatest

import mill.api.Logger
import mill.internal.PrefixLogger

/**
 * The logger of one task of a nested evaluation, as Mill's evaluation builds it over the logger passed to `execute`.
 * Each write is made while the task's prompt line is set, as Mill makes it while the task runs.
 */
final class NestedTaskLogger(evaluationLogger: Logger, key: String, label: String) {

  private val logger = PrefixLogger(evaluationLogger, Seq(key), message = label)

  def debug(line: String): Unit = logger.withPromptLine(logger.debug(line))

  /** Logs `lines` in one write, as a compiler logs the lines of one diagnostic. */
  def logsInOneWrite(lines: Seq[String]): Unit = logger.withPromptLine(logger.info(lines.mkString("\n")))
}
