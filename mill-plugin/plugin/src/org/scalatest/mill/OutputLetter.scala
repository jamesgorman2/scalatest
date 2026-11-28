package org.scalatest.mill

/** @param output the output the letter selects, as a failure message names it */
private[mill] enum OutputLetter(val character: Char, val output: String) {
  case HumanReadable extends OutputLetter('H', "human-readable output")
  case Progress extends OutputLetter('P', "progress output")
  case Json extends OutputLetter('J', "JSON output")
}
