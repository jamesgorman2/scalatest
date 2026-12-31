package org.scalatest.mill.workers

import org.scalatest.consolidation.{ForkGroup, Worker}

extension (forkGroup: ForkGroup) {

  private[mill] def description: String = s"fork group ${forkGroup.position}"
}

extension (worker: Worker) {

  private[mill] def description: String = s"worker ${worker.index.value} of ${worker.forkGroup.description}"
}
