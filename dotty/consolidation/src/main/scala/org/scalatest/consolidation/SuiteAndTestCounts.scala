package org.scalatest.consolidation

import org.scalatest.consolidation.ExecutionNodeTree.withDescendants
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.ModuleResultState
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.ScopeState
import org.scalatest.consolidation.testresults.state.SuiteState
import org.scalatest.consolidation.testresults.state.TestState

/**
 * How many suites and tests are expected, and how many have ended in each way.
 *
 * @param moreSuitesExpected true if a module's test classes are still to become known
 * @param moreTestsExpected  true if more suites are expected, or if a suite is still to start
 */
private[consolidation] final case class SuiteAndTestCounts(
  suitesExpected: Int,
  suitesSucceeded: Int,
  suitesFailed: Int,
  suitesAborted: Int,
  testsExpected: Int,
  testsSucceeded: Int,
  testsFailed: Int,
  testsCanceled: Int,
  testsIgnored: Int,
  testsPending: Int,
  moreSuitesExpected: Boolean,
  moreTestsExpected: Boolean
) {

  def suitesEnded: Int = suitesSucceeded + suitesFailed + suitesAborted

  def testsEnded: Int = testsSucceeded + testsFailed + testsCanceled + testsIgnored + testsPending

  def plus(other: SuiteAndTestCounts): SuiteAndTestCounts =
    SuiteAndTestCounts(
      suitesExpected + other.suitesExpected,
      suitesSucceeded + other.suitesSucceeded,
      suitesFailed + other.suitesFailed,
      suitesAborted + other.suitesAborted,
      testsExpected + other.testsExpected,
      testsSucceeded + other.testsSucceeded,
      testsFailed + other.testsFailed,
      testsCanceled + other.testsCanceled,
      testsIgnored + other.testsIgnored,
      testsPending + other.testsPending,
      moreSuitesExpected || other.moreSuitesExpected,
      moreTestsExpected || other.moreTestsExpected
    )
}

private[consolidation] object SuiteAndTestCounts {

  val none: SuiteAndTestCounts = SuiteAndTestCounts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, moreSuitesExpected = false, moreTestsExpected = false)

  private val suiteExpected: SuiteAndTestCounts = none.copy(suitesExpected = 1)

  private val testExpected: SuiteAndTestCounts = none.copy(testsExpected = 1)

  def of(consolidation: ConsolidatedTestResultState): SuiteAndTestCounts = sum(consolidation.shownModules.map(countsOf))

  private def sum(counts: Vector[SuiteAndTestCounts]): SuiteAndTestCounts = counts.foldLeft(none)(_.plus(_))

  private def countsOf(module: ModuleResultState): SuiteAndTestCounts = {
    val suites = module.runs.flatMap(_.suites)
    val canAddSuites = !module.testClassesAreKnown && !module.complete && !module.consolidationEndedFirst
    val countsOfRuns = sum(suites.flatMap(_.withDescendants).map(countsOf))
    countsOfRuns.copy(
      suitesExpected = countsOfRuns.suitesExpected + module.waitingTestClasses.size + module.testClassesNotRun.size,
      moreSuitesExpected = canAddSuites,
      moreTestsExpected = canAddSuites || module.waitingTestClasses.nonEmpty || suites.exists(hasSuiteStillToStart)
    )
  }

  private def countsOf(node: ExecutionNode): SuiteAndTestCounts =
    node match {
      case suite: SuiteState => countsOf(suite)
      case test: TestState   => countsOf(test)
      case _: ScopeState     => none
    }

  private def countsOf(suite: SuiteState): SuiteAndTestCounts =
    suite.outcome match {
      case Some(NodeResultState.NotRun(_) | NodeResultState.Aborted(AbortCause.NotRun)) => suiteExpected
      case Some(NodeResultState.Aborted(_))                                             => suiteExpected.copy(suitesAborted = 1)
      // In an open run, neither a running suite nor a completed one has an outcome.
      case _ if !hasEnded(suite) => suiteExpected
      case _ if suite.failed     => suiteExpected.copy(suitesFailed = 1)
      case _                     => suiteExpected.copy(suitesSucceeded = 1)
    }

  private def countsOf(test: TestState): SuiteAndTestCounts =
    test.outcome match {
      case Some(NodeResultState.Succeeded)   => testExpected.copy(testsSucceeded = 1)
      case Some(_: NodeResultState.Failed)   => testExpected.copy(testsFailed = 1)
      case Some(_: NodeResultState.Canceled) => testExpected.copy(testsCanceled = 1)
      case Some(NodeResultState.Ignored)     => testExpected.copy(testsIgnored = 1)
      case Some(NodeResultState.Pending)     => testExpected.copy(testsPending = 1)
      case _                                 => testExpected
    }

  /**
   * A suite that has ended cannot start the suites in it that have not started. A suite whose `run` method is called
   * directly never reports that it started, so it counts as still to start until its run, or a suite around it, ends.
   */
  private def hasSuiteStillToStart(node: ExecutionNode): Boolean =
    node match {
      case suite: SuiteState if hasEnded(suite)       => false
      case suite: SuiteState if isStillToStart(suite) => true
      case _                                          => node.children.exists(hasSuiteStillToStart)
    }

  private def isStillToStart(suite: SuiteState): Boolean = suite.outcome.isEmpty && suite.duration.startedAt.isEmpty

  private def hasEnded(suite: SuiteState): Boolean = suite.duration.endedAt.nonEmpty
}
