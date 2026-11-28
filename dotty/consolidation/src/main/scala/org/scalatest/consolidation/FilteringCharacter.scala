package org.scalatest.consolidation

/**
 * A filtering character of an output argument, which omits one kind of node or message from that argument's
 * human-readable output.
 *
 * A node it names keeps its line, without its messages, where a node beneath it is kept. A scope is omitted where all
 * its child scopes and tests are omitted. A module, run or suite, a note, an alert and the summary line are never
 * omitted.
 */
enum FilteringCharacter {

  /** `c`: succeeded tests, each execution that succeeded where a test was executed more than once. */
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

  private[consolidation] def names(node: AssembledNode): Boolean = {
    val outcome = node.execution.outcome
    this match {
      case SucceededTests => node.kind == NodeKind.Test && outcome.contains(NodeOutcome.Succeeded)
      case IgnoredTests => node.kind == NodeKind.Test && outcome.contains(NodeOutcome.Ignored)
      case PendingTests => node.kind == NodeKind.Test && outcome.contains(NodeOutcome.Pending)
      case PendingScopes => node.kind == NodeKind.Scope && outcome.contains(NodeOutcome.Pending)
      case InfoMessages | MarkupMessages => false
    }
  }

  private[consolidation] def names(message: ProvidedMessage): Boolean =
    this match {
      case InfoMessages => message.kind == MessageKind.Info
      case MarkupMessages => message.kind == MessageKind.Markup
      case SucceededTests | IgnoredTests | PendingTests | PendingScopes => false
    }
}
