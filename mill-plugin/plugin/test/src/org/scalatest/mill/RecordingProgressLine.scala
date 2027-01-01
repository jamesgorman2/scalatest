package org.scalatest.mill

import org.scalatest.mill.output.ProgressLine

private[mill] final class RecordingProgressLine extends ProgressLine {

  private var currentText: Option[String] = None

  /** The text that the line shows, or `None` if the line is not there. */
  def shownText: Option[String] = currentText

  def show(text: String): Unit = currentText = Some(text)

  def remove(): Unit = currentText = None
}
