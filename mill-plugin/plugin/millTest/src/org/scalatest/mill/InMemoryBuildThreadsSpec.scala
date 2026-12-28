package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.concurrent.duration.Duration

final class InMemoryBuildThreadsSpec extends AnyWordSpec with should.Matchers {

  private final class WaitingThread {

    val threads: InMemoryBuildThreads = new InMemoryBuildThreads

    var canContinue: Boolean = false

    var steps: Vector[String] = Vector.empty

    threads.start("waiting thread") {
      threads.locked { steps :+= "waits" }
      threads.waitUntil(canContinue)
      threads.locked { steps :+= "continues" }
    }
  }

  private def runThreadThatThrows(threads: InMemoryBuildThreads, thrown: Throwable): Unit = {
    val hasEnded = new CountDownLatch(1)
    threads.start("failing thread", onEnd = hasEnded.countDown()) { throw thrown }
    hasEnded.await()
  }

  "Waiting for the threads of an in-memory build to become idle" when {
    "a thread waits for a condition that is false" should {
      "return while the thread is still waiting" in {
        val waiting = new WaitingThread
        waiting.threads.awaitIdle()

        waiting.threads.locked(waiting.steps) shouldBe Seq("waits")
      }
    }

    "the condition that a thread waits for becomes true" should {
      "return only after the thread has continued" in {
        val waiting = new WaitingThread
        waiting.threads.awaitIdle()

        // The lock stops the woken thread from continuing before `awaitIdle` checks it.
        waiting.threads.locked {
          waiting.canContinue = true
          waiting.threads.awaitIdle()
          waiting.steps
        } shouldBe Seq("waits", "continues")
      }
    }

    "a thread has thrown an error" should {
      "throw the error only once" in {
        val threads = new InMemoryBuildThreads
        threads.start("failing thread") { throw new LinkageError("no such method") }

        the[LinkageError] thrownBy threads.awaitIdle() should have message "no such method"
        noException shouldBe thrownBy(threads.awaitIdle())
      }
    }

    "several threads have thrown errors" should {
      "throw the first error, with the later one as a suppressed exception" in {
        val threads = new InMemoryBuildThreads
        val later = new IllegalStateException("could not halt")
        runThreadThatThrows(threads, new LinkageError("no such method"))
        runThreadThatThrows(threads, later)

        val thrown = the[LinkageError] thrownBy threads.awaitIdle()
        thrown.getSuppressed shouldBe Array(later)
      }
    }

    "two threads have thrown the same error" should {
      "throw the error without a suppressed exception" in {
        val threads = new InMemoryBuildThreads
        val error = new LinkageError("no such method")
        runThreadThatThrows(threads, error)
        runThreadThatThrows(threads, error)

        val thrown = the[LinkageError] thrownBy threads.awaitIdle()
        thrown.getSuppressed shouldBe empty
      }
    }

    "a thread does not become idle within the time limit" should {
      val message = "the in-memory build did not become idle: still waiting for endless thread"

      def withEndlessThread[A](test: InMemoryBuildThreads => A): A = {
        val threads = new InMemoryBuildThreads(timeLimit = Duration.Zero)
        val end = new CountDownLatch(1)
        threads.start("endless thread")(end.await())
        try {
          test(threads)
        } finally {
          end.countDown()
        }
      }

      "throw an error that names the thread" in {
        withEndlessThread { threads =>
          the[IllegalStateException] thrownBy threads.awaitIdle() should have message message
        }
      }

      "throw the error of another thread, with the time limit error as a suppressed exception" in {
        withEndlessThread { threads =>
          runThreadThatThrows(threads, new LinkageError("no such method"))

          val thrown = the[LinkageError] thrownBy threads.awaitIdle()
          thrown.getSuppressed.map(_.getMessage) shouldBe Array(message)
        }
      }
    }
  }
}
