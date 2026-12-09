package org.scalatest.mill

import scala.collection.mutable

/** The steps an evaluation of `scalatest/test` took through its test doubles, in the order taken, and which writes the build allowed anywhere. */
private[mill] final class RecordedSteps {

  private val takenSteps = mutable.Buffer.empty[String]
  private val writingStepsAllowedAnywhere = mutable.Buffer.empty[String]
  private var writesAllowedAnywhere = false

  def taken: Seq[String] = takenSteps.toSeq

  /** The steps that write to the file system, taken while the build allowed writes outside the command's folder. */
  def writesTakenWhileAllowedAnywhere: Seq[String] = writingStepsAllowedAnywhere.toSeq

  def take(step: String): Unit = takenSteps += step

  def takeWriting(step: String): Unit = {
    take(step)
    if (writesAllowedAnywhere) {
      writingStepsAllowedAnywhere += step
    }
  }

  def allowingWritesAnywhere[A](write: => A): A = {
    val allowedBefore = writesAllowedAnywhere
    writesAllowedAnywhere = true
    try {
      write
    } finally {
      writesAllowedAnywhere = allowedBefore
    }
  }
}
