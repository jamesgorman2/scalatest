package mill.scalatest

import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import mill.api.Logger
import mill.internal.PrefixLogger

/** Makes the calls that Mill's evaluation makes on the prompt of the logger that it is given. */
final class EvaluationPrompt(logger: Logger, taskCount: Int) {

  private val tasksStarted = new AtomicInteger

  private val tasksEnded = new AtomicInteger

  /** As in Mill, an evaluation that an error ends does not clear the prompt. */
  def whileEvaluationRuns[A](evaluation: => Either[Throwable, A]): Either[Throwable, A] =
    logger.prompt.withPromptUnpaused {
      val result = evaluation
      result.foreach(_ => logger.prompt.clearPromptStatuses())
      result
    }

  /** @param task receives the log that Mill gives the task */
  def whileTaskRuns[A](name: String)(task: Logger => A): A = {
    val taskLog = PrefixLogger(logger, Seq(tasksStarted.incrementAndGet().toString), keySuffix = s"/$taskCount", message = name)
    taskLog.withPromptLine {
      setHeader()
      val result = task(taskLog)
      tasksEnded.incrementAndGet()
      setHeader()
      result
    }
  }

  private def setHeader(): Unit = logger.prompt.setPromptHeaderPrefix(s"${ tasksEnded.get }/$taskCount, ${ taskCount - tasksEnded.get } left")
}

object EvaluationPrompt {

  /** Makes the calls that Mill makes on the prompt of an exclusive command's log while the command runs. */
  def whileExclusiveCommandRuns[A](log: Logger)(command: => A): A =
    log.withPromptLine {
      log.prompt.logPrefixedLine(log.logKey, new ByteArrayOutputStream, logToOut = false)
      log.prompt.withPromptPaused(command)
    }
}
