package org.scalatest

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class ChainedStatusSpec extends AnyWordSpec with Matchers {

  // If each status completed the next inside its own completion, this many would overflow the 10 MB stack that .jvmopts sets.
  private val chainLength = 200000

  "A chain of statuses whose work is all skipped" should {
    "complete its last status once its first completes, however long the chain is" in {
      val first = new ScalaTestStatefulStatus
      val last = (1 to chainLength).foldLeft[Status](first)((previous, _) => previous.thenRunUnless(true)(SucceededStatus))
      noException should be thrownBy first.setCompleted()
      last.isCompleted() shouldBe true
    }
  }
}
