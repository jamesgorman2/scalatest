package org.scalatest.consolidation

/**
 * A filtering character of an output argument, which omits one kind of node or message from that argument's output.
 * The library carries it with the output argument's sink but does not yet apply it.
 */
enum FilteringCharacter {

  /** `c`: succeeded tests. */
  case SucceededTests

  /** `x`: ignored tests. */
  case IgnoredTests

  /** `e`: pending tests. */
  case PendingTests

  /** `o`: info messages. */
  case InfoMessages

  /** `m`: markup messages. */
  case MarkupMessages

  /** `r`: pending scopes. */
  case PendingScopes
}
