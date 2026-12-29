package org.scalatest

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class ChainedStatusSpec extends AnyWordSpec with Matchers {

  // If each status completed the next one recursively, a chain this long would overflow the 10 MB stack that .jvmopts sets.
  private val chainLength = 200000

  "A chain of statuses that skips all its work" should {
    "complete the last status when the first completes, even if the chain is very long" in {
      val first = new ScalaTestStatefulStatus
      val last = (1 to chainLength).foldLeft[Status](first)((previous, _) => previous.thenRunUnless(true)(SucceededStatus))
      noException should be thrownBy first.setCompleted()
      last.isCompleted() shouldBe true
    }
  }
}
