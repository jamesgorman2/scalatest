package org.scalatest.mill.evaluation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class MillExecutionSpec extends AnyWordSpec with should.Matchers {

  "A copy of an execution with failFast set" when {
    "the execution has a failFast field" should {
      for (failFast <- Seq(false, true)) {
        s"have failFast $failFast when given $failFast, and every other field equal" in {
          val execution = MillExecutionSpec.ExecutionWithFailFast(threadCount = 4, failFast = !failFast, workspace = "out")
          MillExecution.copyWithFailFast(execution, failFast) shouldBe execution.copy(failFast = failFast)
        }
      }
    }

    "the execution has no failFast field" should {
      "fail, naming the execution's class" in {
        val thrown = the[IllegalStateException] thrownBy MillExecution.copyWithFailFast(MillExecutionSpec.ExecutionWithoutFailFast(threadCount = 4), failFast = false)
        thrown.getMessage shouldBe s"${classOf[MillExecutionSpec.ExecutionWithoutFailFast].getName} does not have a failFast field"
      }
    }
  }
}

private object MillExecutionSpec {

  final case class ExecutionWithFailFast(threadCount: Int, failFast: Boolean, workspace: String) {
    // Mirrors `Execution`'s narrower constructor, so the copy test fails if `copyWithFailFast` picks any constructor
    // but the widest.
    def this(threadCount: Int, failFast: Boolean) = this(threadCount, failFast, "default")
  }

  final case class ExecutionWithoutFailFast(threadCount: Int)
}
