package org.scalatest.consolidation.testresults.state

import org.scalatest.ScalaTestVersions
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.NodeOutcome.AbortCause

/**
 * The current state of a consolidated test command.
 *
 * @param selectors the module selectors, in the order in which they were added
 * @param modules   the modules, ordered by name
 */
final case class ConsolidationState private[consolidation](
  duration:    TimeRange,
  attachments: Attachments,
  buildTool:   BuildTool,
  selectors:   Vector[ModuleSelector],
  modules:     Vector[ModuleState]
) extends Node with Completable {

  lazy val hasTestResult: Boolean = modules.exists(_.hasTestResult)

  lazy val failed: Boolean = attachments.failures.nonEmpty || modules.exists(_.failed)

  lazy val outcome: Option[NodeOutcome] = Option.when(attachments.failures.nonEmpty)(NodeOutcome.Aborted(AbortCause.FailureAttached))

  lazy val complete: Boolean = duration.endedAt.nonEmpty
}

object ConsolidationState {

  /** The version of `com.edc:scalatest-core_3` that this library was built with. The JSON output writes it as `scalaTestVersion`. */
  val scalaTestVersion: String = ScalaTestVersions.ScalaTestVersion
}
