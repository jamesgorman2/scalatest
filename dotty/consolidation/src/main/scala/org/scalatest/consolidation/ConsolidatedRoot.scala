package org.scalatest.consolidation

private[consolidation] trait ConsolidatedNode {

  def outcome: Option[NodeOutcome]

  protected def failureAttached: Boolean

  protected def childFailed: Boolean

  /**
   * True where the node has a failing outcome, has a failure attached, or has a child that failed. Every outcome other
   * than `Succeeded`, `Ignored` and `Pending` is failing.
   */
  def failed: Boolean = failedOnceWorkedOut

  // Each node's children are fixed when it is built, so the answer is worked out once, not once for each ancestor.
  private lazy val failedOnceWorkedOut: Boolean = outcome.exists(_.isFailing) || failureAttached || childFailed
}

private[consolidation] final case class ConsolidatedRun(number: RunNumber, assembled: AssembledRun) {

  def outcome: Option[NodeOutcome] = assembled.eventStream.outcome

  def reason: Option[RunAbortReason] = assembled.eventStream.abortReason

  def failed: Boolean = assembled.eventStream.failed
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
) extends ConsolidatedNode {

  /**
   * True where a failure is attached to the module, or where one of its runs has failed. A run has failed where it is
   * aborted or stopped, or where a suite, scope or test in it has failed. A suite, scope or test has failed where its
   * outcome is any other than `Succeeded`, `Ignored` and `Pending`, or where a suite, scope or test below it has failed.
   */
  override def failed: Boolean = super.failed

  protected def failureAttached: Boolean = attachments.failures.nonEmpty

  protected def childFailed: Boolean = runs.exists(_.failed)
}

private[consolidation] object ConsolidatedModule {

  def of(name: ModuleName, outcome: Option[NodeOutcome], times: TimeRange, runs: Seq[AssembledRun], attachments: Attachments): ConsolidatedModule = {
    val numberedRuns = runs.toVector
      .sortBy(_.worker)(AssembledRun.numberingOrder)
      .zipWithIndex
      .map((run, index) => ConsolidatedRun(RunNumber(index + 1), run))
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
) extends ConsolidatedNode {

  /** True where a failure is attached to the root, or where one of its modules has failed (see [[ConsolidatedModule#failed]]). */
  override def failed: Boolean = super.failed

  protected def failureAttached: Boolean = attachments.failures.nonEmpty

  protected def childFailed: Boolean = modules.exists(_.failed)

  private[consolidation] def runs: Vector[AssembledRun] = modules.flatMap(_.runs.map(_.assembled))
}
