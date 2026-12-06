package org.scalatest.consolidation

import org.scalactic.source
import org.scalatest.Informing

private[consolidation] trait ButStep { this: Informing =>

  def But(message: String)(implicit pos: source.Position): Unit = {
    info(s"But $message")(pos)
  }
}
