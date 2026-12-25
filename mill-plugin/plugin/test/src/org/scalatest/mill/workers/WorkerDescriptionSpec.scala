package org.scalatest.mill.workers

import org.scalatest.consolidation.ForkGroup
import org.scalatest.matchers.should
import org.scalatest.mill.Workers.workerOf
import org.scalatest.wordspec.AnyWordSpec

final class WorkerDescriptionSpec extends AnyWordSpec with should.Matchers {

  "A worker" should {
    "be described by its index and its fork group, without its module" in {
      workerOf(1, 2).description shouldBe "worker 2 of fork group 1"
    }
  }

  "A fork group" should {
    "be described by its position, without its module" in {
      ForkGroup.at(1).description shouldBe "fork group 1"
    }
  }
}
