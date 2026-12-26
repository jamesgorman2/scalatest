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

final class StopOfWaitingTestsSpec extends AnyFreeSpec with Matchers {

  // A pool whose threads are all busy until `runQueued` is called, so everything that a suite distributes waits.
  private final class QueueingExecutorService(queue: QueueingExecutionContext) extends AbstractExecutorService {
    def execute(task: Runnable): Unit = queue.execute(task)
    def shutdown(): Unit = ()
    def shutdownNow(): java.util.List[Runnable] = Collections.emptyList
    def isShutdown: Boolean = false
    def isTerminated: Boolean = false
    def awaitTermination(timeout: Long, unit: TimeUnit): Boolean = true
  }

  private final class StoppingTests(queue: QueueingExecutionContext, stop: () => Assertion) {

    private var startedInOrder = Vector.empty[String]

    def started: Vector[String] = startedInOrder

    private def start(testName: String): Assertion = {
      startedInOrder :+= testName
      stop()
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

  private def runOf(newSuite: StoppingTests => Suite, stopper: Stopper, eventLog: Option[InMemoryEventLog], stop: () => Assertion): StoppedRun = {
    val queue = new QueueingExecutionContext
    val tests = new StoppingTests(queue, stop)
    val status = new ScalaTestStatefulStatus
    val args = Args(passingNoEventOn, stopper)
    val distributor = new ConcurrentDistributor(args, new QueueingExecutorService(queue))
    val startOfSuite = TestEventLogEmitter.startOfTopLevelSuiteFor(eventLog.map(_.emitter))
    new SuiteRunner(newSuite(tests), args.copy(distributor = Some(distributor)), status, TestEventLogHandOff.none, startOfSuite).run()
    queue.runQueued()
    StoppedRun(tests.started, status.isCompleted(), eventLog.fold(Vector.empty)(_.lines.map(TestEventLogDecoder.decode)))
  }

  private def runHaltedByAFailedTestOf(newSuite: StoppingTests => Suite): StoppedRun = {
    val stopper = Stopper.default
    val eventLog = new InMemoryEventLog
    eventLog.emitter.haltAtFirstFailure(stopper)
    runOf(newSuite, stopper, Some(eventLog), () => fail("halts the run"))
  }

  private def runWithoutTheEmitterStoppedByATestOf(newSuite: StoppingTests => Suite): StoppedRun = {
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

  private def onAThreadWithASmallStack[A](body: => A): A = {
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

  "With the emitter on, once a test has failed and halted the run" - {

    distributedWork.foreach { (distributed, newSuite) =>
      s"a distributed $distributed that does not start lets the run complete" in {
        runHaltedByAFailedTestOf(newSuite).hasCompleted shouldBe true
      }
    }

    "a suite that runs its tests in random order" - {

      "starts no queued test" in {
        runHaltedByAFailedTestOf(testsInRandomOrder).startedTests should have size 1
      }

      "completes its run" in {
        runHaltedByAFailedTestOf(testsInRandomOrder).hasCompleted shouldBe true
      }
    }

    "a suite of asynchronous tests with an ExecutionContext of its own" - {

      "starts no chained test or scope, and reports no chained ignored test" in {
        runHaltedByAFailedTestOf(asynchronousTests).eventsOfTestsAndScopes shouldBe Vector("TestStarting", "TestFailed")
      }

      "completes its run" in {
        runHaltedByAFailedTestOf(asynchronousTests).hasCompleted shouldBe true
      }

      "completes its run where thousands of its tests do not start" in {
        onAThreadWithASmallStack(runHaltedByAFailedTestOf(manyAsynchronousTests)).hasCompleted shouldBe true
      }
    }
  }

  "With the emitter off, once a test has requested a stop" - {

    distributedWork.foreach { (distributed, newSuite) =>
      s"a distributed $distributed that does not start keeps the run from completing" in {
        runWithoutTheEmitterStoppedByATestOf(newSuite).hasCompleted shouldBe false
      }
    }

    "a suite that runs its tests in random order still starts each queued test" in {
      runWithoutTheEmitterStoppedByATestOf(testsInRandomOrder).startedTests should contain theSameElementsAs Vector("first", "second", "third")
    }

    "a suite of asynchronous tests with an ExecutionContext of its own still starts each chained test" in {
      // The test in the scope is not yet chained when the stop is requested: ScalaTest chains a scope's tests only as the
      // scope starts.
      runWithoutTheEmitterStoppedByATestOf(asynchronousTests).startedTests shouldBe Vector("first", "second")
    }
  }
}
