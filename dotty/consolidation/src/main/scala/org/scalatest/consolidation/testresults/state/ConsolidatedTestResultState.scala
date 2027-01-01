package org.scalatest.consolidation.testresults.state

import org.scalatest.ScalaTestVersions
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause

/**
 * The result of a consolidated test command at one moment.
 *
 * @param attachments the captured output and the failures that do not belong to a module
 * @param selectors   the module selectors, in the order in which they were added
 * @param modules     the modules, ordered by name
 */
final case class ConsolidatedTestResultState private[consolidation](
  duration:    TimeRange,
  attachments: Attachments,
  buildTool:   BuildTool,
  selectors:   Vector[ModuleSelector],
  modules:     Vector[ModuleResultState]
) extends Node with Completable {

  lazy val hasTestResult: Boolean = modules.exists(_.hasTestResult)

  lazy val failed: Boolean = attachments.failures.nonEmpty || modules.exists(_.failed)

  lazy val outcome: Option[NodeResultState] = Option.when(attachments.failures.nonEmpty)(NodeResultState.Aborted(AbortCause.FailureAttached))

  lazy val complete: Boolean = duration.endedAt.nonEmpty

  /**
   * The modules whose results human-readable output, the counts line and terse progress show: every module except those
   * in which no test matched.
   */
  private[consolidation] def shownModules: Vector[ModuleResultState] = modules.filterNot(_.outcome.contains(NodeResultState.NoTestsMatched))
}

object ConsolidatedTestResultState {

  /**
   * The version of `com.edc:scalatest-core_3` that this library was built with. The JSON output writes it as
   * `scalaTestVersion`.
   */
  val scalaTestVersion: String = ScalaTestVersions.ScalaTestVersion
}
