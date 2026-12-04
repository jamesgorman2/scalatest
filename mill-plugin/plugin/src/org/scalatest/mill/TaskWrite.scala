package org.scalatest.mill

import scala.collection.immutable.ArraySeq

private[mill] enum LineStream {
  case Stdout
  case Stderr
}

/** One write as a task made it, before any capture changed it: one or more lines, each with its line terminator where it has one. */
private[mill] final case class TaskWrite(bytes: ArraySeq[Byte], stream: LineStream)
