package org.scalatest.consolidation

import org.scalatest.events.DecodedThrowable
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogEvent

private[consolidation] object LinkedThrowables {

  def relinked(
    throwable: DecodedThrowable,
    cause: => Option[DecodedThrowable],
    suppressed: => IndexedSeq[DecodedThrowable] = Vector.empty
  ): DecodedThrowable =
    new DecodedThrowable(
      throwable.className,
      throwable.message,
      throwable.stackDepth,
      throwable.isPropertyCheckFailure,
      throwable.stackTrace,
      cause,
      suppressed
    )

  /** The event, with the throwable it carries relinked where it is a `TestFailed`. */
  def withFailureRelinked(relink: DecodedThrowable => DecodedThrowable)(event: RunEvent): RunEvent =
    event.decoded match {
      case TestEventLogEvent.ScalaTestEvent(execution, failed: TestEvent.TestFailed) =>
        RunEvent.of(TestEventLogEvent.ScalaTestEvent(execution, failed.copy(throwable = failed.throwable.map(relink))))
      case _ =>
        event
    }
}
