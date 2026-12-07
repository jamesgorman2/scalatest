package org.scalatest.consolidation

/**
 * A filtering character of an output argument, which omits one kind of node or message from that argument's
 * human-readable or JSON output.
 */
enum FilteringCharacter(val character: Char) {

  /** `c`: succeeded tests; where a test was executed more than once, each execution that succeeded. */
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

  private[consolidation] def names(node: AssembledNode): Boolean =
    namedKindAndOutcome.exists(_.matches(node))

  private[consolidation] def names(message: ProvidedMessage): Boolean = namedMessage.contains(message.kind)

  private def namedKindAndOutcome: Option[FilteringCharacter.NodeKindAndOutcome] =
    this match {
      case SucceededTests => Some(FilteringCharacter.NodeKindAndOutcome(NodeKind.Test, NodeOutcome.Succeeded))
      case IgnoredTests => Some(FilteringCharacter.NodeKindAndOutcome(NodeKind.Test, NodeOutcome.Ignored))
      case PendingTests => Some(FilteringCharacter.NodeKindAndOutcome(NodeKind.Test, NodeOutcome.Pending))
      case PendingScopes => Some(FilteringCharacter.NodeKindAndOutcome(NodeKind.Scope, NodeOutcome.Pending))
      case InfoMessages | MarkupMessages => None
    }

  private def namedMessage: Option[MessageKind] =
    this match {
      case InfoMessages => Some(MessageKind.Info)
      case MarkupMessages => Some(MessageKind.Markup)
      case SucceededTests | IgnoredTests | PendingTests | PendingScopes => None
    }
}

object FilteringCharacter {

  private final case class NodeKindAndOutcome(kind: NodeKind, outcome: NodeOutcome) {

    def matches(node: AssembledNode): Boolean = node.kind == kind && node.execution.outcome.contains(outcome)
  }
}
