package org.scalatest.consolidation

/**
 * An output formatting, which changes how an output prints its lines, as its case states below. An output argument gives
 * an output formatting by its `character`.
 */
enum OutputFormatting(val character: Char) {

  /** `w`: prints the lines without colour. */
  case WithoutColour extends OutputFormatting('w')

  /** `d`: prints the duration of each shown node that has one, as ScalaTest's `-oD` does for a test. */
  case Durations extends OutputFormatting('d')
}
