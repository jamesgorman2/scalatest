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

/** One write as a task made it, before any capture changed it: one or more lines, each with its line terminator where it has one. */
private[mill] final case class TaskWrite(bytes: ArraySeq[Byte], stream: LineStream)
