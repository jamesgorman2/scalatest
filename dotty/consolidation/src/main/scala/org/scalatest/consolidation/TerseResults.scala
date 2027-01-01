package org.scalatest.consolidation

import java.time.Instant
import scala.collection.mutable
import org.scalatest.consolidation.ExecutionNodeTree.withDescendants
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.ModuleResultState
import org.scalatest.consolidation.testresults.state.NodeResultState
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.consolidation.testresults.state.RunResultState
import org.scalatest.consolidation.testresults.state.ScopeState
import org.scalatest.consolidation.testresults.state.SuiteState
import org.scalatest.consolidation.testresults.state.TestState
import org.scalatest.events.NodeId
import org.scalatest.tools.AnsiGreen
import org.scalatest.tools.AnsiRed
import org.scalatest.tools.AnsiYellow

/**
 * Gives the characters of terse progress. An instance remembers the characters that it has given, so use one for each
 * file, and give it the states of one consolidation in the order in which they were read. It is not thread-safe.
 */
private[scalatest] final class TerseResults {

  private val modules = mutable.Map.empty[ModuleName, TerseResultsOfModule]

  /** One character for each result that is in this state and was not in an earlier one, in the order in which to write them. */
  def newIn(consolidation: ConsolidatedTestResultState): Vector[Segment] =
    consolidation.shownModules
      .flatMap(module => modules.getOrElseUpdate(module.name, new TerseResultsOfModule).newIn(module))
      .sorted(TerseResult.byEndTime)
      .map(_.character)
}

private final class TerseResultsOfModule {

  private val runs = mutable.Map.empty[RunOfWorker, TerseResultsOfRun]
  private var closed = false

  def newIn(module: ModuleResultState): Vector[TerseResult] =
    if (closed) {
      Vector.empty
    } else {
      closed = module.complete || module.consolidationEndedFirst
      val resultsOfRuns = RunOfWorker.identified(module.runs).flatMap { (identity, run) =>
        runs.getOrElseUpdate(identity, new TerseResultsOfRun).newIn(run, closesRun = closed || run.complete)
      }
      if (closed) {
        runs.clear()
        resultsOfRuns ++ module.runs.flatMap(TerseResult.ofIgnoredTestsWithoutEvent) ++ TerseResult.ofFailure(module)
      } else {
        resultsOfRuns
      }
    }
}

private final class TerseResultsOfRun {

  private var timesGiven = Map.empty[CharacterOfNode, Int]
  private var closed = false

  /**
   * Leaves out the ignored tests that have no event, which only the end of the module settles.
   *
   * @param closesRun true if the run, its module or the consolidation has ended
   */
  def newIn(run: RunResultState, closesRun: Boolean): Vector[TerseResult] =
    if (closed) {
      Vector.empty
    } else {
      closed = closesRun
      val results = notYetGiven(TerseResult.ofSuitesAndTests(run))
      if (closed) {
        timesGiven = Map.empty
        results ++ TerseResult.ofAbort(run)
      } else {
        timesGiven = results.map(_.characterOfNode).foldLeft(timesGiven)((times, character) => times.updated(character, times.getOrElse(character, 0) + 1))
        results
      }
    }

  // The executions of one node share its path, and their order in the tree can change. They are therefore counted, and
  // not told apart.
  private def notYetGiven(inTreeOrder: Vector[TerseResult]): Vector[TerseResult] =
    inTreeOrder.zipWithIndex
      .groupBy((result, _) => result.characterOfNode)
      .toVector
      .flatMap((character, found) => found.sortBy((result, _) => result)(TerseResult.byEndTime).drop(timesGiven.getOrElse(character, 0)))
      .sortBy((_, treePosition) => treePosition)
      .map((result, _) => result)
}

/**
 * Identifies a run in its module. The run's number does not, because it changes when a run is added before it.
 *
 * @param position the run's 0-based position among the runs of its worker, or among the runs without a worker
 */
private final case class RunOfWorker(worker: Option[Worker], position: Int)

private object RunOfWorker {

  def identified(runs: Vector[RunResultState]): Vector[(RunOfWorker, RunResultState)] =
    // The runs of one worker are next to each other, in the order in which they were added.
    runs.zipWithIndex.map((run, index) => RunOfWorker(run.worker, index - runs.indexWhere(_.worker == run.worker)) -> run)
}

private final case class CharacterOfNode(path: Option[NodeId], character: Segment)

/**
 * @param path    empty for a run or a module
 * @param endedAt empty if the result has its place by its position in the tree, and not by a time
 */
private final case class TerseResult(character: Segment, path: Option[NodeId], endedAt: Option[Instant]) {

  def characterOfNode: CharacterOfNode = CharacterOfNode(path, character)
}

private object TerseResult {

  /** Results without an end time come last, and are equal to each other, so that a stable sort keeps the order of the tree. */
  val byEndTime: Ordering[TerseResult] = Ordering.by(result => (result.endedAt.isEmpty, result.endedAt))

  private val ignored: Segment = Segment("I", AnsiYellow)

  def ofSuitesAndTests(run: RunResultState): Vector[TerseResult] =
    for (node <- nodesOf(run); character <- characterOf(node)) yield TerseResult(character, Some(node.path), node.duration.endedAt)

  def ofIgnoredTestsWithoutEvent(run: RunResultState): Vector[TerseResult] =
    nodesOf(run).collect { case test: TestState if isIgnoredWithoutEvent(test) => TerseResult(ignored, Some(test.path), endedAt = None) }

  // Without an end time, because the character must follow those of the run's suites, which can lack one.
  def ofAbort(run: RunResultState): Option[TerseResult] =
    run.outcome.collect { case _: NodeResultState.Aborted => TerseResult(Segment("R", AnsiRed), path = None, endedAt = None) }

  // Without an end time, because the character must follow those of the module's runs.
  def ofFailure(module: ModuleResultState): Option[TerseResult] =
    Option.when(module.outcome.exists(_.isFailing))(TerseResult(Segment("M", AnsiRed), path = None, endedAt = None))

  private def nodesOf(run: RunResultState): Vector[ExecutionNode] = run.suites.flatMap(_.withDescendants)

  private def isIgnoredWithoutEvent(test: TestState): Boolean =
    test.duration.endedAt.isEmpty && test.outcome.contains(NodeResultState.Ignored)

  private def characterOf(node: ExecutionNode): Option[Segment] =
    node match {
      case suite: SuiteState                              => suite.outcome.flatMap(characterOfSuite)
      case test: TestState if isIgnoredWithoutEvent(test) => None
      case test: TestState                                => test.outcome.flatMap(characterOfTest)
      case _: ScopeState                                  => None
    }

  private def characterOfSuite(outcome: NodeResultState): Option[Segment] =
    outcome match {
      case NodeResultState.Aborted(AbortCause.NotRun) => None
      case _: NodeResultState.Aborted                 => Some(Segment("A", AnsiRed))
      case _                                          => None
    }

  private def characterOfTest(outcome: NodeResultState): Option[Segment] =
    outcome match {
      case NodeResultState.Succeeded   => Some(Segment(".", AnsiGreen))
      case _: NodeResultState.Failed   => Some(Segment("F", AnsiRed))
      case _: NodeResultState.Canceled => Some(Segment("C", AnsiYellow))
      case NodeResultState.Ignored     => Some(ignored)
      case NodeResultState.Pending     => Some(Segment("P", AnsiYellow))
      case _                           => None
    }
}
