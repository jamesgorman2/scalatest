package org.scalatest.mill

import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.events.TestClassName

private[mill] object PlannedForkGroups {

  def workerOf(position: Int, index: Int = 0): Worker = Worker(ForkGroup.at(position), WorkerIndex(index))

  /**
   * The fork group at `position` of a module's two, in the folder `group-<position>`, holding the classes but not a
   * planned worker.
   */
  def forkGroupAt(position: Int, testClasses: Seq[TestClassName] = Nil): PlannedForkGroup =
    PlannedForkGroup(ForkGroup.at(position), ForkGroupLabel.of(position, 2), PathUnderModule(s"group-$position"), testClasses, Nil)
}
