package org.scalatest.consolidation

import org.scalatest.events.DecodedThrowable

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
}
