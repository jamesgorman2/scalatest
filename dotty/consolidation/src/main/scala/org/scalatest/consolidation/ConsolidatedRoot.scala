package org.scalatest.consolidation

private[consolidation] final case class ConsolidatedRun(
  number:    RunNumber,
  outcome:   Option[NodeOutcome],
  reason:    Option[RunAbortReason],
  assembled: AssembledRun
) {

  val failed: Boolean = FailedNode.whether(outcome, errorAttached = false, childFailed = assembled.eventStream.topLevelSuites.exists(_.failed))
}

/**
 * A module of the consolidated tree.
 *
 * @param outcome `Aborted` where a failure is attached to the module, and none otherwise
 */
final class ConsolidatedModule private[consolidation] (
  val name:                               ModuleName,
  val outcome:                            Option[NodeOutcome],
  private[consolidation] val times:       TimeRange,
  private[consolidation] val runs:        Vector[ConsolidatedRun],
  private[consolidation] val attachments: Attachments
) {

  /**
   * True where the module has a failing outcome, has a failure attached, or holds a run that failed. A run fails where
   * it has a failing outcome or holds a suite that failed, and a suite, scope or test fails where it has a failing
   * outcome or one of its children failed. Every outcome other than `Succeeded`, `Ignored` and `Pending` is failing.
   */
  val failed: Boolean = FailedNode.whether(outcome, errorAttached = attachments.failures.nonEmpty, childFailed = runs.exists(_.failed))
}

private[consolidation] object ConsolidatedModule {

  def of(name: ModuleName, outcome: Option[NodeOutcome], times: TimeRange, runs: Seq[AssembledRun], attachments: Attachments): ConsolidatedModule = {
    val numberedRuns = runs.toVector
      .sortBy(_.worker)(AssembledRun.numberingOrder)
      .zipWithIndex
      .map((run, index) => ConsolidatedRun(RunNumber(index + 1), run.eventStream.outcome, run.eventStream.abortReason, run))
    new ConsolidatedModule(name, outcome, times, numberedRuns, attachments)
  }
}

/**
 * The root of the consolidated tree.
 *
 * @param outcome `Aborted` where a failure is attached to the root, and none otherwise
 * @param modules the modules, ordered by name
 */
final class ConsolidatedRoot private[consolidation] (
  private[consolidation] val buildTool:       BuildTool,
  private[consolidation] val moduleSelectors: Seq[ModuleSelector],
  val outcome:                                Option[NodeOutcome],
  private[consolidation] val times:           TimeRange,
  val modules:                                Vector[ConsolidatedModule],
  private[consolidation] val attachments:     Attachments
) {

  /** True where the root has a failing outcome, has a failure attached, or holds a module that failed (see [[ConsolidatedModule#failed]]). */
  val failed: Boolean = FailedNode.whether(outcome, errorAttached = attachments.failures.nonEmpty, childFailed = modules.exists(_.failed))

  private[consolidation] def runs: Vector[AssembledRun] = modules.flatMap(_.runs.map(_.assembled))
}
