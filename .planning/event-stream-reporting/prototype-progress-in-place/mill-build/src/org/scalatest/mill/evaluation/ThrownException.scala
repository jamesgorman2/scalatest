package org.scalatest.mill.evaluation

import mill.api.Result

private[mill] final case class ThrownException(className: String, message: Option[String], cause: Option[ThrownException]) {

  // The exception's message, as Mill writes a task's error, or its class name where it does not have one, such as an
  // `ExceptionInInitializerError`. Each cause follows, since a cause can carry what went wrong.
  def error: String = (message.getOrElse(className) +: causes.map(cause => s"caused by ${cause.description}")).mkString(", ")

  private def description: String = message.fold(className)(text => s"$className: $text")

  private def causes: Seq[ThrownException] = cause.toSeq.flatMap(direct => direct +: direct.causes)
}

private[mill] object ThrownException {

  /** The error message `scalatest/test` reports for a task that threw `throwable`. */
  def errorOf(throwable: Throwable): String =
    // A failed Coursier resolution reaches a task as an exception whose message begins and ends with a line break.
    from(throwable).error.strip

  def from(throwable: Throwable): ThrownException = {
    val className = throwable match {
      // Mill can replace an exception with a `SerializedException`, as it does one returned over RPC. Only its `info`
      // gives the original's class name.
      case serialized: Result.SerializedException => serialized.info.clsName
      case other => other.getClass.getName
    }
    ThrownException(className, Option(throwable.getMessage), Option(throwable.getCause).map(from))
  }
}
