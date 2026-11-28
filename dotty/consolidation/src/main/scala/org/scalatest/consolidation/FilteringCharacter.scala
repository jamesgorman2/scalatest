package org.scalatest.consolidation

/**
 * A filtering character of an output argument, which omits one kind of node or message from that argument's
 * human-readable output.
 *
 * - A node it names keeps its line as a header, without its messages, where a node beneath it is kept.
 * - A scope is omitted where all its child scopes and tests are omitted.
 * - Modules, runs, suites and the summary line are never omitted.
 * - No filtering character names a note or an alert, so a note or alert is omitted only where its node is omitted or
 *   kept as a header.
 */
enum FilteringCharacter {

  /** `c`: succeeded tests; where a test was executed more than once, each execution that succeeded. */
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
