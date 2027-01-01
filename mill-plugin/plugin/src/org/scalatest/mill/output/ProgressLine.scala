package org.scalatest.mill.output

/** The one line that progress output updates in place, on a console where Mill redraws its prompt. */
trait ProgressLine {

  /** Adds the line if it is not there, and replaces its text. */
  def show(text: String): Unit

  /** Does nothing if the line is not there. */
  def remove(): Unit
}
