package org.scalatest.consolidation

/**
 * An output formatting, which changes how an output is written, as its case states below. An output argument gives an
 * output formatting by its `character`.
 */
enum OutputFormatting(val character: Char) {

  /** `w`: prints the lines without colour. */
  case WithoutColour extends OutputFormatting('w')

  /** `d`: prints the duration of each shown node that has one, as ScalaTest's `-oD` does for a test. */
  case Durations extends OutputFormatting('d')

  /** `t`: writes progress output as terse progress. Human-readable output ignores it. */
  case Terse extends OutputFormatting('t')
}
