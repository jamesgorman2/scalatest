package org.scalatest.consolidation

import org.scalatest.consolidation.ExecutionNodeTree.kind
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.Message
import org.scalatest.consolidation.testresults.state.MessageKind
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.consolidation.testresults.state.NodeResultState

/**
 * An output filter, which omits one kind of node or message from the output of a [[HumanReadableWriter]] or a
 * [[JsonWriter]] it is given to, as its case states below. An output argument gives an output filter by its `character`.
 *
 * - The messages of an omitted node are omitted with it.
 * - A node that an output filter matches is kept as a header, without its messages, if a node beneath it is kept.
 * - A scope that contains scopes or tests is omitted if the output filters omit all of them, unless the scope has
 *   failed or is not run.
 * - Modules, runs and suites are never omitted. Test classes that are not run are also never omitted.
 * - Captured output is never omitted.
 * - Each run's summary still counts every test.
 *
 * `mill-plugin/README.md` § Formatting and filtering characters states the rules in full.
 */
enum OutputFilter(val character: Char) {

  /** `c`: succeeded tests; where a test was executed more than once, each execution that succeeded. */
  case SucceededTests extends OutputFilter('c')

  /** `x`: ignored tests. */
  case IgnoredTests extends OutputFilter('x')

  /** `e`: pending tests. */
  case PendingTests extends OutputFilter('e')

  /** `o`: info messages. */
  case InfoMessages extends OutputFilter('o')

  /** `m`: markup messages. */
  case MarkupMessages extends OutputFilter('m')

  /** `r`: pending scopes. */
  case PendingScopes extends OutputFilter('r')

  private[consolidation] def matches(node: ExecutionNode): Boolean =
    nodeKindAndOutcome.exists(_.matches(node))

  private[consolidation] def matches(message: Message): Boolean =
    messageKind.contains(message.kind)

  private def nodeKindAndOutcome: Option[OutputFilter.NodeKindAndOutcome] =
    this match {
      case SucceededTests => Some(OutputFilter.NodeKindAndOutcome(NodeKind.Test, NodeResultState.Succeeded))
      case IgnoredTests => Some(OutputFilter.NodeKindAndOutcome(NodeKind.Test, NodeResultState.Ignored))
      case PendingTests => Some(OutputFilter.NodeKindAndOutcome(NodeKind.Test, NodeResultState.Pending))
      case PendingScopes => Some(OutputFilter.NodeKindAndOutcome(NodeKind.Scope, NodeResultState.Pending))
      case InfoMessages | MarkupMessages => None
    }

  private def messageKind: Option[MessageKind] =
    this match {
      case InfoMessages => Some(MessageKind.Info)
      case MarkupMessages => Some(MessageKind.Markup)
      case SucceededTests | IgnoredTests | PendingTests | PendingScopes => None
    }
}

object OutputFilter {

  private final case class NodeKindAndOutcome(kind: NodeKind, outcome: NodeResultState) {

    def matches(node: ExecutionNode): Boolean = node.kind == kind && node.outcome.contains(outcome)
  }
}
