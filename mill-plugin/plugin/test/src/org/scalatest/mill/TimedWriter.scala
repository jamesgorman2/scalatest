package org.scalatest.mill

import org.scalatest.consolidation.Writer
import scala.concurrent.duration.FiniteDuration

/** Records each text that it receives, with the time at which it was written. */
private[mill] final class TimedWriter(tickScheduler: SteppedTickScheduler) extends Writer {

  private var received: Vector[(FiniteDuration, String)] = Vector.empty

  private var error: Option[Throwable] = None

  def writes: Seq[(FiniteDuration, String)] = received

  def texts: Seq[String] = received.map((_, text) => text)

  /** Every later write throws the error, until `recover` is called. */
  def breakWith(error: Throwable): Unit = this.error = Some(error)

  def recover(): Unit = error = None

  def print(flush: Boolean)(text: String): Unit = record(text)

  def println(line: String): Unit = record(line)

  def flush(): Unit = ()

  private def record(text: String): Unit = {
    error.foreach(throw _)
    received :+= tickScheduler.now -> text
  }
}
