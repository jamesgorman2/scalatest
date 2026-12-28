package org.scalatest.mill

import java.util.concurrent.CountDownLatch
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.concurrent.duration.Duration

final class SteppedThreadsSpec extends AnyWordSpec with should.Matchers {

  private final class WaitingThread {

    val threads: SteppedThreads = new SteppedThreads

    var mayGoOn: Boolean = false

    var steps: Vector[String] = Vector.empty

    threads.start("waiting thread") {
      threads.locked { steps :+= "waits" }
      threads.waitUntil(mayGoOn)
      threads.locked { steps :+= "has gone on" }
    }
  }

  private def runToFailure(threads: SteppedThreads, thrown: Throwable): Unit = {
    val hasEnded = new CountDownLatch(1)
    threads.start("failing thread", onEnd = hasEnded.countDown()) { throw thrown }
    hasEnded.await()
  }

  "Awaiting rest" when {
    "a thread waits for what has not become true" should {
      "return while the thread waits" in {
        val waiting = new WaitingThread
        waiting.threads.awaitRest()

        waiting.threads.locked(waiting.steps) shouldBe Seq("waits")
      }
    }

    "what a thread waits for has become true" should {
      "return only once the thread has gone on" in {
        val waiting = new WaitingThread
        waiting.threads.awaitRest()

        // The lock keeps the woken thread from going on before `awaitRest` looks at it.
        waiting.threads.locked {
          waiting.mayGoOn = true
          waiting.threads.awaitRest()
          waiting.steps
        } shouldBe Seq("waits", "has gone on")
      }
    }

    "an error has escaped a thread" should {
      "throw the error, once" in {
        val threads = new SteppedThreads
        threads.start("failing thread") { throw new LinkageError("no such method") }

        the[LinkageError] thrownBy threads.awaitRest() should have message "no such method"
        noException shouldBe thrownBy(threads.awaitRest())
      }
    }

    "several errors have escaped" should {
      "throw the first, with the later one as suppressed" in {
        val threads = new SteppedThreads
        val later = new IllegalStateException("could not halt")
        runToFailure(threads, new LinkageError("no such method"))
        runToFailure(threads, later)

        val thrown = the[LinkageError] thrownBy threads.awaitRest()
        thrown.getSuppressed shouldBe Array(later)
      }
    }

    "the same error has escaped two threads" should {
      "throw it with nothing suppressed" in {
        val threads = new SteppedThreads
        val error = new LinkageError("no such method")
        runToFailure(threads, error)
        runToFailure(threads, error)

        val thrown = the[LinkageError] thrownBy threads.awaitRest()
        thrown.getSuppressed shouldBe empty
      }
    }

    "a thread does not come to rest within the time limit" should {
      val message = "the in-memory build did not come to rest: still waiting for endless thread"

      def withEndlessThread[A](test: SteppedThreads => A): A = {
        val threads = new SteppedThreads(timeLimit = Duration.Zero)
        val end = new CountDownLatch(1)
        threads.start("endless thread")(end.await())
        try {
          test(threads)
        } finally {
          end.countDown()
        }
      }

      "name the thread" in {
        withEndlessThread { threads =>
          the[IllegalStateException] thrownBy threads.awaitRest() should have message message
        }
      }

      "throw an error that has escaped another thread first" in {
        withEndlessThread { threads =>
          runToFailure(threads, new LinkageError("no such method"))

          val thrown = the[LinkageError] thrownBy threads.awaitRest()
          thrown.getSuppressed.map(_.getMessage) shouldBe Array(message)
        }
      }
    }
  }
}
