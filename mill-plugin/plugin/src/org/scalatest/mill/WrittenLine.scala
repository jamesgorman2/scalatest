package org.scalatest.mill

import scala.collection.immutable.ArraySeq

private[mill] enum LineStream {
  case Stdout
  case Stderr
}

/** One line as a task wrote it, before any capture changed it, with its line terminator where it has one. */
private[mill] final case class WrittenLine(bytes: ArraySeq[Byte], stream: LineStream)
