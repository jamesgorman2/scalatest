package org.scalatest.mill

import org.scalactic.source
import org.scalatest.Informing

private[mill] trait GherkinKeywords { this: Informing =>

  def Rule(title: String)(body: => Unit)(using pos: source.Position): Unit = {
    info(s"Rule: $title")(using pos)
    body
  }

  def But(message: String)(using pos: source.Position): Unit = info(s"But $message")(using pos)
}
