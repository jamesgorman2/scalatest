package org.scalatest.mill

import org.scalactic.source
import org.scalatest.Informing

/** Writes a journey's text to the output of its test. A journey is not a scenario, so its steps have no Gherkin keyword. */
private[mill] trait JourneyKeywords { this: Informing =>

  def Goal(goal: String)(using pos: source.Position): Unit = info(s"Goal: $goal")(using pos)

  def Step(step: String)(using pos: source.Position): Unit = info(step)(using pos)
}
