package org.scalatest.consolidation

/** A filtering character of an output argument, which names one kind of node or message to omit from that argument's output. */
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
