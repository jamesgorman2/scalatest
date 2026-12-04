package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import scala.collection.immutable.ArraySeq

private[mill] enum LineStream {
  case Stdout
  case Stderr

  def capturedLineOf(text: String): CapturedLine =
    this match {
      case Stdout => CapturedLine.Stdout(text)
      case Stderr => CapturedLine.Stderr(text)
    }
}

/** One write by a task, unchanged: zero or more lines, the last of which may have no line ending. */
private[mill] final case class TaskWrite(bytes: ArraySeq[Byte], stream: LineStream)
