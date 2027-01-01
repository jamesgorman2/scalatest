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

  /** The characters that this state adds to those already given, in the order in which to write them. */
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
      closed = module.isFinal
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
   * Leaves out the ignored tests that have no event. Their characters wait until the module or the consolidation has
   * ended, because until then the module can turn out to have no test that matched.
   *
   * @param closesRun true if the run, its module or the consolidation has ended
   */
  def newIn(run: RunResultState, closesRun: Boolean): Vector[TerseResult] =
    if (closed) {
      Vector.empty
    } else {
      closed = closesRun
      val inTreeOrder = TerseResult.ofSuitesAndTests(run)
      val notYetGiven = inTreeOrder.diff(alreadyGiven(inTreeOrder))
      if (closed) {
        timesGiven = Map.empty
        notYetGiven.map(_.result) ++ TerseResult.ofAbort(run)
      } else {
        notYetGiven.map(_.characterOfNode).foreach(countAsGiven)
        notYetGiven.map(_.result)
      }
    }

  // The executions of a suite or test share a node path, and their order in the tree can change. They are therefore
  // counted, and not told apart. Each character is given in the first state read after its execution ends, so those
  // already given belong to the executions that ended earliest.
  private def alreadyGiven(results: Vector[TerseResultOfNode]): Vector[TerseResultOfNode] =
    results.groupBy(_.characterOfNode).toVector.flatMap { (characterOfNode, executions) =>
      val earliestEndedFirst = executions.sortBy(_.result)(TerseResult.byEndTime)
      earliestEndedFirst.take(timesGivenOf(characterOfNode))
    }

  private def countAsGiven(characterOfNode: CharacterOfNode): Unit =
    timesGiven = timesGiven.updated(characterOfNode, timesGivenOf(characterOfNode) + 1)

  private def timesGivenOf(characterOfNode: CharacterOfNode): Int = timesGiven.getOrElse(characterOfNode, 0)
}

/**
 * Identifies a run in its module. The run's number does not, because it changes when a run is added before it.
 *
 * @param position the run's 0-based position among the runs of its worker, or among the runs without a worker
 */
private final case class RunOfWorker(worker: Option[Worker], position: Int)

private object RunOfWorker {

  /** The runs of one worker must be in the order in which they were added. */
  def identified(runs: Vector[RunResultState]): Vector[(RunOfWorker, RunResultState)] = {
    val runsSeenOf = mutable.Map.empty[Option[Worker], Int].withDefaultValue(0)
    runs.map { run =>
      val position = runsSeenOf(run.worker)
      runsSeenOf(run.worker) = position + 1
      RunOfWorker(run.worker, position) -> run
    }
  }
}

private final case class CharacterOfNode(path: NodeId, character: Segment)

private final case class TerseResultOfNode(path: NodeId, result: TerseResult) {

  def characterOfNode: CharacterOfNode = CharacterOfNode(path, result.character)
}

/** @param endedAt empty if the result is ordered by its position in the tree */
private final case class TerseResult(character: Segment, endedAt: Option[Instant])

private object TerseResult {

  /** Results without an end time come last, and are equal to each other, so that a stable sort keeps the order of the tree. */
  val byEndTime: Ordering[TerseResult] = Ordering.by(result => (result.endedAt.isEmpty, result.endedAt))

  private val ignored: Segment = Segment("I", AnsiYellow)

  def ofSuitesAndTests(run: RunResultState): Vector[TerseResultOfNode] =
    for (node <- nodesOf(run); character <- characterOf(node)) yield TerseResultOfNode(node.path, TerseResult(character, node.duration.endedAt))

  def ofIgnoredTestsWithoutEvent(run: RunResultState): Vector[TerseResult] =
    nodesOf(run).collect { case test: TestState if isIgnoredWithoutEvent(test) => TerseResult(ignored, endedAt = None) }

  // Without an end time, because the character must follow those of the run's suites, which can lack one.
  def ofAbort(run: RunResultState): Option[TerseResult] =
    run.outcome.collect { case _: NodeResultState.Aborted => TerseResult(Segment("R", AnsiRed), endedAt = None) }

  // Without an end time, because the character must follow those of the module's runs.
  def ofFailure(module: ModuleResultState): Option[TerseResult] =
    Option.when(module.outcome.exists(_.isFailing))(TerseResult(Segment("M", AnsiRed), endedAt = None))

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
