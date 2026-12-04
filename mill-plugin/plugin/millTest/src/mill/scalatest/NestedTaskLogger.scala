package mill.scalatest

import mill.api.Logger
import mill.internal.PrefixLogger
import org.scalatest.mill.PromptKey
import org.scalatest.mill.TaskLabel

/**
 * The logger of one task of a nested evaluation, as Mill's evaluation builds it over the logger passed to `execute`.
 * Each write is made while the task's prompt line is set, as Mill makes it while the task runs.
 */
final class NestedTaskLogger(evaluationLogger: Logger, key: PromptKey, label: TaskLabel) {

  private val logger = PrefixLogger(evaluationLogger, key.parts, message = label.value)

  def debug(line: String): Unit = logger.withPromptLine(logger.debug(line))
}
