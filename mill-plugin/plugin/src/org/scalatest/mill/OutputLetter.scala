package org.scalatest.mill

/** An output letter of an output argument, which selects one output that the argument writes. */
private[mill] enum OutputLetter(val character: Char) {
  case HumanReadable extends OutputLetter('H')
  case Progress extends OutputLetter('P')
  case Json extends OutputLetter('J')
}
