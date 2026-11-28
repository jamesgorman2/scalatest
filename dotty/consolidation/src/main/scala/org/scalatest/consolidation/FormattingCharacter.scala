package org.scalatest.consolidation

/** A formatting character of an output argument, which changes how that argument's human-readable output prints its lines. */
enum FormattingCharacter(val character: Char) {

  /** `w`: prints the lines without colour. */
  case WithoutColour extends FormattingCharacter('w')

  /** `d`: prints the duration of each node shown that has one, as ScalaTest's `-oD` prints a test's duration. */
  case Durations extends FormattingCharacter('d')
}
