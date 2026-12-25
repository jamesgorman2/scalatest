package org.scalatest.mill

import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex

private[mill] object Workers {

  def workerOf(position: Int, index: Int = 0): Worker = Worker(ForkGroup.at(position), WorkerIndex(index))
}
