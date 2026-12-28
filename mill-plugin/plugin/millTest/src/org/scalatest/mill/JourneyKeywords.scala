package org.scalatest.mill

import org.scalactic.source
import org.scalatest.Informing

/** Writes the text of a journey to the test output. The steps of a journey do not have Gherkin keywords. */
private[mill] trait JourneyKeywords { this: Informing =>

  def Goal(goal: String)(using pos: source.Position): Unit = info(s"Goal: $goal")(using pos)

  def Step(step: String)(using pos: source.Position): Unit = info(step)(using pos)
}
