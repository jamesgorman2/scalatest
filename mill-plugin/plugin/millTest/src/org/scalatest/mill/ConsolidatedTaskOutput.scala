package org.scalatest.mill

import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.output.CapturePeriod
import org.scalatest.mill.output.tasks.TaskOutputNodes

/**
 * A consolidation that takes the output of `tasks`, each named by its label. Public, so that the tests in
 * `mill.scalatest` can use it.
 */
final class ConsolidatedTaskOutput(tasks: Map[ModuleName, Seq[String]]) {

  private val consolidation = SelectedModulesConsolidation.start(tasks.keys.toSeq)

  val nodes: TaskOutputNodes = TaskOutputNodes.from[String](consolidation, tasks, _ => Nil)

  val period: CapturePeriod = new CapturePeriod

  def end(): Unit = {
    period.end(())
    consolidation.end()
  }

  def of(module: ModuleName): Seq[CapturedIO] = consolidation.state.modules.filter(_.name == module).flatMap(_.attachments.output)

  def ofTheRoot: Seq[CapturedIO] = consolidation.state.attachments.output

  def ofEveryNode: Seq[CapturedIO] = ofTheRoot ++ consolidation.state.modules.flatMap(_.attachments.output)
}
