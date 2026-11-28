package org.scalatest.consolidation

/** A filtering character of an output argument, which names one kind of node or message to omit from that argument's output. */
enum FilteringCharacter(val character: Char) {

  /** `c`: succeeded tests. */
  case SucceededTests extends FilteringCharacter('c')

  /** `x`: ignored tests. */
  case IgnoredTests extends FilteringCharacter('x')

  /** `e`: pending tests. */
  case PendingTests extends FilteringCharacter('e')

  /** `o`: info messages. */
  case InfoMessages extends FilteringCharacter('o')

  /** `m`: markup messages. */
  case MarkupMessages extends FilteringCharacter('m')

  /** `r`: pending scopes. */
  case PendingScopes extends FilteringCharacter('r')
}
