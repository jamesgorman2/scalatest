package mill.scalatest

import mill.api.Logger
import mill.internal.PrefixLogger
import org.scalatest.mill.output.tasks.TaskLabel

/**
 * The logger of one task of a nested evaluation, as Mill's evaluation builds it over the logger passed to `execute`.
 * It makes each write with the task's prompt line set, as Mill does while the task runs.
 */
final class NestedTaskLogger(evaluationLogger: Logger, key: Seq[String], label: TaskLabel) {

  private val logger = PrefixLogger(evaluationLogger, key, message = label.value)

  /** Logs `text`, which may hold several lines, in one write. */
  def info(text: String): Unit = logger.withPromptLine(logger.info(text))

  def debug(line: String): Unit = logger.withPromptLine(logger.debug(line))

  /** Writes Mill's line that the task failed. */
  def taskFailed(): Unit = logger.withPromptLine(logger.error(s"${ label.value } task failed"))
}
