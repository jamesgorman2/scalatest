package org.scalatest.mill

private[mill] enum OutputLetter(val character: Char) {
  case HumanReadable extends OutputLetter('H')
  case Progress extends OutputLetter('P')
  case Json extends OutputLetter('J')
}
