package org.scalatest.consolidation

import org.scalatest.consolidation.ExecutionNodeTree.withDescendants
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.ModuleResultState
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.ScopeState
import org.scalatest.consolidation.testresults.state.SuiteState
import org.scalatest.consolidation.testresults.state.TestState
import org.scalatest.tools.AnsiCyan
import org.scalatest.tools.AnsiGreen
import org.scalatest.tools.AnsiRed
import org.scalatest.tools.AnsiYellow

private[consolidation] final case class SummaryCounts(
  suitesExpected: Int,
  completed: Int,
  aborted: Int,
  testsExpected: Int,
  testsRun: Int,
  succeeded: Int,
  failed: Int,
  canceled: Int,
  ignored: Int,
  pending: Int
) {

  def plus(other: SummaryCounts): SummaryCounts =
    SummaryCounts(
      suitesExpected + other.suitesExpected,
      completed + other.completed,
      aborted + other.aborted,
      testsExpected + other.testsExpected,
      testsRun + other.testsRun,
      succeeded + other.succeeded,
      failed + other.failed,
      canceled + other.canceled,
      ignored + other.ignored,
      pending + other.pending
    )
}

private[consolidation] object SummaryCounts {

  val none: SummaryCounts = SummaryCounts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)

  def of(modules: Seq[ModuleResultState]): SummaryCounts = modules.map(countsOf).foldLeft(none)(_.plus(_))

  private def countsOf(module: ModuleResultState): SummaryCounts = {
    val nodeCounts = for {
      run <- module.runs
      suite <- run.suites
      node <- suite.withDescendants
    } yield countsOf(node)
    nodeCounts.foldLeft(none.copy(suitesExpected = module.testClassesNotRun.size))(_.plus(_))
  }

  private def countsOf(node: ExecutionNode): SummaryCounts =
    (node, node.outcome) match {
      case (_: SuiteState, None) => none.copy(suitesExpected = 1, completed = 1)
      case (_: SuiteState, Some(NodeResultState.Aborted(AbortCause.NotRun))) => none.copy(suitesExpected = 1)
      case (_: SuiteState, Some(_: NodeResultState.Aborted)) => none.copy(suitesExpected = 1, aborted = 1)
      case (_: SuiteState, _) => none.copy(suitesExpected = 1)
      case (_: TestState, Some(NodeResultState.Ignored)) => none.copy(ignored = 1)
      case (_: TestState, Some(NodeResultState.Succeeded)) => testRun.copy(succeeded = 1)
      case (_: TestState, Some(_: NodeResultState.Failed)) => testRun.copy(failed = 1)
      case (_: TestState, Some(_: NodeResultState.Canceled)) => testRun.copy(canceled = 1)
      case (_: TestState, Some(NodeResultState.Pending)) => testRun.copy(pending = 1)
      case (_: TestState, _) => none.copy(testsExpected = 1)
      case (_: ScopeState, _) => none
    }

  private val testRun: SummaryCounts = none.copy(testsExpected = 1, testsRun = 1)
}

private[consolidation] object SummaryLine {

  def of(modules: Seq[ModuleResultState]): Vector[Segment] = segmentsOf(SummaryCounts.of(modules))

  private def segmentsOf(counts: SummaryCounts): Vector[Segment] = {
    import counts.*
    Vector(
      cyan(s"Suites: $completed of $suitesExpected completed, "),
      Segment(s"$aborted aborted", AnsiRed),
      cyan(s". Tests: $testsRun of $testsExpected run: "),
      Segment(s"succeeded $succeeded", AnsiGreen),
      cyan(", "),
      Segment(s"failed $failed", AnsiRed),
      cyan(", "),
      Segment(s"canceled $canceled", AnsiYellow),
      cyan(", "),
      Segment(s"ignored $ignored", AnsiYellow),
      cyan(", "),
      Segment(s"pending $pending", AnsiYellow)
    )
  }

  private def cyan(text: String): Segment = Segment(text, AnsiCyan)
}
