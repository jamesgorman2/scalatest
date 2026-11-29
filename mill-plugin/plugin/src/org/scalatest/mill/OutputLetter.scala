package org.scalatest.mill

private[mill] enum OutputLetter(val character: Char, val outputName: String) {
  case HumanReadable extends OutputLetter('H', "human-readable output")
  case Progress extends OutputLetter('P', "progress output")
  case Json extends OutputLetter('J', "JSON output")
}
