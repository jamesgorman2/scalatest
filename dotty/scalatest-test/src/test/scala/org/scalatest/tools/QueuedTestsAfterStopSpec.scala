package org.scalatest.tools

import java.util.Collections
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit
import org.scalatest.Args
import org.scalatest.Assertion
import org.scalatest.ParallelTestExecution
import org.scalatest.RandomTestOrder
import org.scalatest.ScalaTestStatefulStatus
import org.scalatest.Stopper
import org.scalatest.Suite
import org.scalatest.Suites
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.funspec.AsyncFunSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.funsuite.AsyncFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.samples.QueueingExecutionContext
import org.scalatest.tools.EventLogRecording.passingNoEventOn
import scala.concurrent.ExecutionContext
import scala.concurrent.Future
import scala.concurrent.Promise
import scala.util.Try

final class QueuedTestsAfterStopSpec extends AnyFreeSpec with Matchers {

  // Acts as a pool whose threads are all busy until `runQueued` is called, so all distributed tests and suites wait.
  private final class QueueingExecutorService(queue: QueueingExecutionContext) extends AbstractExecutorService {
    def execute(task: Runnable): Unit = queue.execute(task)
    def shutdown(): Unit = ()
    def shutdownNow(): java.util.List[Runnable] = Collections.emptyList
    def isShutdown: Boolean = false
    def isTerminated: Boolean = false
    def awaitTermination(timeout: Long, unit: TimeUnit): Boolean = true
  }

  private final class StoppingTests(queue: QueueingExecutionContext, stopRun: () => Assertion) {

    private var startedInOrder = Vector.empty[String]

    def started: Vector[String] = startedInOrder

    private def start(testName: String): Assertion = {
      startedInOrder :+= testName
      stopRun()
    }

    final class DistributedSpec extends AnyFunSuite with ParallelTestExecution {
      override def newInstance: DistributedSpec = new DistributedSpec
      test("first")(start("first"))
      test("second")(start("second"))
    }

    final class NestedSpec(testName: String) extends AnyFunSuite {
      override def suiteId: String = testName
      test(testName)(start(testName))
    }

    final class InRandomOrderSpec extends AnyFunSuite with RandomTestOrder {
      override def newInstance: InRandomOrderSpec = new InRandomOrderSpec
      test("first")(start("first"))
      test("second")(start("second"))
      test("third")(start("third"))
    }

    final class AsynchronousSpec extends AsyncFunSpec {
      implicit override def executionContext: ExecutionContext = queue
      it("first")(Future(start("first")))
      it("second")(Future(start("second")))
      ignore("ignored")(Future(start("ignored")))
      describe("scope") {
        it("in the scope")(Future(start("in the scope")))
      }
    }

    final class ManyAsynchronousSpec extends AsyncFunSuite {
      implicit override def executionContext: ExecutionContext = queue
      (1 to 2000).map(number => s"test $number").foreach(testName => test(testName)(Future(start(testName))))
    }
  }

  private final case class StoppedRun(startedTests: Vector[String], hasCompleted: Boolean, eventLog: Vector[TestEventLogEvent]) {

    def eventsOfTestsAndScopes: Vector[String] =
      eventLog.collect {
        case TestEventLogEvent.ScalaTestEvent(_, event) if !event.isInstanceOf[TestEvent.SuiteStarting] && !event.isInstanceOf[TestEvent.SuiteCompleted] =>
          event.getClass.getSimpleName
      }
  }

  private def runOf(newSuite: StoppingTests => Suite, stopper: Stopper, eventLog: Option[InMemoryEventLog], stopRun: () => Assertion): StoppedRun = {
    val queue = new QueueingExecutionContext
    val tests = new StoppingTests(queue, stopRun)
    val status = new ScalaTestStatefulStatus
    val args = Args(passingNoEventOn, stopper)
    val distributor = new ConcurrentDistributor(args, new QueueingExecutorService(queue))
    val startOfSuite = TestEventLogEmitter.startOfTopLevelSuiteFor(eventLog.map(_.emitter))
    new SuiteRunner(newSuite(tests), args.copy(distributor = Some(distributor)), status, TestEventLogHandOff.none, startOfSuite).run()
    queue.runQueued()
    StoppedRun(tests.started, status.isCompleted(), eventLog.fold(Vector.empty)(_.lines.map(TestEventLogDecoder.decode)))
  }

  private def runAndHaltOnFailure(newSuite: StoppingTests => Suite): StoppedRun = {
    val stopper = Stopper.default
    val eventLog = new InMemoryEventLog
    eventLog.emitter.enableHaltOnFailure(stopper)
    runOf(newSuite, stopper, Some(eventLog), () => fail("halts the run"))
  }

  private def runWithoutEmitterAndStop(newSuite: StoppingTests => Suite): StoppedRun = {
    val stopper = Stopper.default
    runOf(
      newSuite,
      stopper,
      None,
      () => {
        stopper.requestStop()
        succeed
      }
    )
  }

  private def runWithSmallStack[A](body: => A): A = {
    val result = Promise[A]()
    val thread = new Thread(null, () => result.complete(Try(body)), "small-stack", 256L * 1024L)
    thread.start()
    thread.join()
    result.future.value.fold(fail("the thread ended without a result"))(_.get)
  }

  private val distributedTests: StoppingTests => Suite = tests => new tests.DistributedSpec
  private val distributedNestedSuites: StoppingTests => Suite = tests => new Suites(new tests.NestedSpec("first"), new tests.NestedSpec("second"))
  private val testsInRandomOrder: StoppingTests => Suite = tests => new tests.InRandomOrderSpec
  private val asynchronousTests: StoppingTests => Suite = tests => new tests.AsynchronousSpec
  private val manyAsynchronousTests: StoppingTests => Suite = tests => new tests.ManyAsynchronousSpec

  private val distributedWork = Seq("test" -> distributedTests, "nested suite" -> distributedNestedSuites)

  "With the emitter on, after a failed test halts the run" - {

    distributedWork.foreach { (distributed, newSuite) =>
      s"the run completes even if a distributed $distributed does not start" in {
        runAndHaltOnFailure(newSuite).hasCompleted shouldBe true
      }
    }

    "a suite that runs its tests in random order" - {

      "does not start any more tests" in {
        runAndHaltOnFailure(testsInRandomOrder).startedTests should have size 1
      }

      "completes" in {
        runAndHaltOnFailure(testsInRandomOrder).hasCompleted shouldBe true
      }
    }

    "a suite of asynchronous tests with its own ExecutionContext" - {

      "does not start any more tests or scopes, and does not report any more ignored tests" in {
        runAndHaltOnFailure(asynchronousTests).eventsOfTestsAndScopes shouldBe Vector("TestStarting", "TestFailed")
      }

      "completes" in {
        runAndHaltOnFailure(asynchronousTests).hasCompleted shouldBe true
      }

      "completes even if thousands of its tests do not start" in {
        runWithSmallStack(runAndHaltOnFailure(manyAsynchronousTests)).hasCompleted shouldBe true
      }
    }
  }

  "With the emitter off, after a test requests a stop" - {

    distributedWork.foreach { (distributed, newSuite) =>
      s"the run does not complete if a distributed $distributed does not start" in {
        runWithoutEmitterAndStop(newSuite).hasCompleted shouldBe false
      }
    }

    "a suite that runs its tests in random order still starts all its tests" in {
      runWithoutEmitterAndStop(testsInRandomOrder).startedTests should contain theSameElementsAs Vector("first", "second", "third")
    }

    "a suite of asynchronous tests with its own ExecutionContext still starts the tests that it has already queued" in {
      // The test in the scope is not queued when the stop is requested, because ScalaTest queues a scope's tests only when
      // the scope starts.
      runWithoutEmitterAndStop(asynchronousTests).startedTests shouldBe Vector("first", "second")
    }
  }
}
