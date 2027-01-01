package org.scalatest.mill

/**
 * Where Mill's console output goes.
 *
 * @param hasTicker if false, Mill runs with `--ticker false`
 * @param size      the width and the height that Mill knows, or `None` where the output goes to a file or a pipe
 */
final case class Terminal(hasTicker: Boolean, size: Option[(Int, Int)]) {

  def isLive: Boolean = hasTicker && size.nonEmpty
}

object Terminal {

  private val usualSize: (Int, Int) = (120, 40)

  val live: Terminal = Terminal(hasTicker = true, Some(usualSize))

  val withTickerOff: Terminal = Terminal(hasTicker = false, Some(usualSize))

  val withoutKnownWidth: Terminal = Terminal(hasTicker = true, size = None)
}
