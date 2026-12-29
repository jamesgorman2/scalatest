package org.scalatest.mill

import org.scalactic.source
import org.scalatest.Informing

private[mill] trait JourneyKeywords { this: Informing =>

  def Goal(goal: String)(using pos: source.Position): Unit = info(s"Goal: $goal")(using pos)

  def Step(step: String)(using pos: source.Position): Unit = info(step)(using pos)
}
