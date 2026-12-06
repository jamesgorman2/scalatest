package org.scalatest.consolidation

import org.scalactic.source
import org.scalatest.Informing

private[consolidation] trait GherkinKeywords { this: Informing =>

  def Rule(title: String)(body: => Unit)(implicit pos: source.Position): Unit = {
    info(s"Rule: $title")(pos)
    body
  }

  def But(message: String)(implicit pos: source.Position): Unit = {
    info(s"But $message")(pos)
  }
}
