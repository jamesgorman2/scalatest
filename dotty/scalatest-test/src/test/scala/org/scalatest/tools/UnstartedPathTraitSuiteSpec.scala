package org.scalatest.tools

import java.lang.management.ManagementFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.scalatest.Args
import org.scalatest.ConfigMapWrapperSuite
import org.scalatest.Distributor
import org.scalatest.DoNotDiscover
import org.scalatest.Filter
import org.scalatest.InvocationContext
import org.scalatest.Reporter
import org.scalatest.ScalaTestStatefulStatus
import org.scalatest.Status
import org.scalatest.Stopper
import org.scalatest.Suite
import org.scalatest.Suites
import org.scalatest.Tracker
import org.scalatest.events.Event
import org.scalatest.events.NodeExecution
import org.scalatest.events.NodePlace
import org.scalatest.events.Ordinal
import org.scalatest.events.SuiteAborted
import org.scalatest.events.SuiteCompleted
import org.scalatest.events.SuiteId
import org.scalatest.events.SuiteStarting
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestFailed
import org.scalatest.events.TestStarting
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.funspec.PathAnyFunSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.tagobjects.Slow
import org.scalatest.tools.PathTraitStopSpec.FailingPathFreeSpec
import org.scalatest.tools.PathTraitStopSpec.FailingPathFunSpec
import org.scalatest.tools.PathTraitStopSpec.FailingSuite

final class UnstartedPathTraitSuiteSpec extends AnyFreeSpec with Matchers {

  import UnstartedPathTraitSuiteSpec.*

  private final case class Run(reported: Vector[Event], eventLog: Vector[TestEventLogEvent]) {

    def reportedSuites: Vector[String] =
      reported.collect {
        case starting: SuiteStarting => starting.suiteId
        case failed: TestFailed => failed.suiteId
      }

    def eventsAtOrBelow(suites: Suite*): Vector[TestEvent] =
      placedEvents.collect { case (execution, event) if execution.node.places.startsWith(placesOf(suites)) => event }

    def resultsIn(suites: Suite*): Vector[(String, String)] =
      resultsOfTests.collect { case (places, testName, result) if places == placesOf(suites) => testName -> result }

    def allResultsOf(suite: Suite): Vector[(String, String)] = {
      val suiteId = SuiteId(suite.suiteId)
      resultsOfTests.collect { case (_ :+ NodePlace.Suite(`suiteId`, _), testName, result) => testName -> result }
    }

    def executionsOf(suites: Suite*): Vector[NodeExecution] =
      placedEvents.collect { case (execution, _) if execution.node.places == placesOf(suites) => execution }.distinct

    private def placesOf(suites: Seq[Suite]): Vector[NodePlace] = suites.map(suite => NodePlace.Suite(SuiteId(suite.suiteId), 0)).toVector

    def lastTestClassEvent: Option[TestEvent] = placedEvents.lastOption.map((_, event) => event)

    private def placedEvents: Vector[(NodeExecution, TestEvent)] =
      eventLog.collect { case TestEventLogEvent.ScalaTestEvent(Some(execution), event) => (execution, event) }

    private def resultsOfTests: Vector[(Vector[NodePlace], String, String)] =
      placedEvents.flatMap { (execution, event) =>
        val testResult = event match {
          case _: TestEvent.TestSucceeded => Some("succeeded")
          case _: TestEvent.TestFailed => Some("failed")
          case _: TestEvent.TestIgnored => Some("ignored")
          case _ => None
        }
        (execution.node.places, testResult) match {
          case (places :+ NodePlace.Test(testName), Some(result)) => Some((places, testName.value, result))
          case _ => None
        }
      }
  }

  private val allResults = Vector(
    "fails first" -> "failed",
    "succeeds" -> "succeeded",
    "is ignored" -> "ignored",
    "in a scope fails later" -> "failed"
  )

  private def runOf(
    suite: Suite,
    stopper: Stopper = Stopper.default,
    shouldHaltOnFailure: Boolean = false,
    filter: Filter = Filter.default,
    distributor: Args => Option[Distributor] = _ => None,
    afterSuite: () => Unit = () => (),
    onEvent: Event => Unit = _ => ()
  ): Run = {
    val eventLog = new InMemoryEventLog
    if (shouldHaltOnFailure) {
      eventLog.emitter.enableHaltOnFailure(stopper)
    }
    val recording = new RecordingReporter
    val reporter = new Reporter {
      def apply(event: Event): Unit = {
        recording(event)
        onEvent(event)
      }
    }
    val args = Args(reporter, stopper, filter)
    run(suite, args.copy(distributor = distributor(args)), Some(eventLog.emitter))
    afterSuite()
    Run(recording.events, eventLog.lines.map(TestEventLogDecoder.decode))
  }

  private def run(suite: Suite, args: Args, emitter: Option[TestEventLogEmitter]): Unit = {
    val status = new ScalaTestStatefulStatus
    new SuiteRunner(suite, args, status, TestEventLogHandOff.none, TestEventLogEmitter.startOfTopLevelSuiteFor(emitter)).run()
    status.waitUntilCompleted()
  }

  private def runAndHaltOnFailure(suite: Suite, filter: Filter = Filter.default): Run = runOf(suite, shouldHaltOnFailure = true, filter = filter)

  private def withOneThread[A](use: ExecutorService => A): A = {
    val thread = Executors.newSingleThreadExecutor()
    try use(thread) finally thread.shutdown()
  }

  // Starts the suites that wait in `distributor` on a new thread, while the current thread records their results.
  private final class LateStart(distributor: WaitingDistributor) {

    private val recordingThread = Thread.currentThread
    private val lateThread = new Thread(() => distributor.runAll())

    def isOnRecordingThread: Boolean = Thread.currentThread eq recordingThread

    def canStart: Boolean = isOnRecordingThread && distributor.hasWaitingSuite && lateThread.getState == Thread.State.NEW

    def start(): Unit = lateThread.start()

    def waitUntilBlockedOrEnded(): Unit = waitUntil(isWaiting(lateThread, recordingThread) || !lateThread.isAlive)

    def isRecordingBlocked: Boolean = isWaiting(recordingThread, lateThread)

    def join(): Unit = {
      lateThread.join(TimeUnit.SECONDS.toMillis(waitLimitSeconds))
      lateThread.isAlive shouldBe false
    }

    private def isWaiting(thread: Thread, lockOwner: Thread): Boolean =
      Option(ManagementFactory.getThreadMXBean.getThreadInfo(thread.getId)).exists(_.getLockOwnerId == lockOwner.getId)
  }

  private def waitUntil(condition: => Boolean): Unit = {
    val deadline = System.nanoTime + TimeUnit.SECONDS.toNanos(waitLimitSeconds)
    while (!condition) {
      if (System.nanoTime > deadline) fail(s"The condition was not met in $waitLimitSeconds s")
      Thread.onSpinWait()
    }
  }

  private val pathTraits: Seq[(String, () => Suite)] = Seq(
    "PathAnyFunSpec" -> (() => new FailingPathFunSpec),
    "PathAnyFreeSpec" -> (() => new FailingPathFreeSpec)
  )

  pathTraits.foreach { (pathTrait, newSuite) =>
    s"The event log records each result of a nested $pathTrait suite once" - {

      "if the run halts before the suite starts" in {
        val nested = newSuite()
        val outer = new Suites(new FailingSuite, nested)
        runAndHaltOnFailure(outer).resultsIn(outer, nested) shouldBe allResults
      }

      "if its outer suite does not start either" in {
        val nested = newSuite()
        val middle = new Suites(nested)
        val outer = new Suites(new FailingSuite, middle)
        runAndHaltOnFailure(outer).resultsIn(outer, middle, nested) shouldBe allResults
      }

      "if the suite is distributed" in {
        val nested = newSuite()
        val outer = new Suites(new FailingSuite, nested)
        val run = withOneThread(thread => runOf(outer, shouldHaltOnFailure = true, distributor = args => Some(new ConcurrentDistributor(args, thread))))
        run.resultsIn(outer, nested) shouldBe allResults
      }

      "if another suite requests a stop before the suite starts" in {
        val stopper = Stopper.default
        val nested = newSuite()
        val outer = new Suites(new StoppingSuite(stopper), nested)
        runOf(outer, stopper).resultsIn(outer, nested) shouldBe allResults
      }

      "if its outer suite aborts before the suite starts" in {
        val nested = newSuite()
        val outer = new AbortingSuite(nested)
        runOf(outer).resultsIn(outer, nested) shouldBe allResults
      }

      "if the suite starts" in {
        val nested = newSuite()
        val outer = new Suites(nested, new FailingSuite)
        runAndHaltOnFailure(outer).resultsIn(outer, nested) shouldBe allResults
      }
    }
  }

  "The results of a nested path-trait suite that does not start" - {

    "are recorded between the SuiteStarting and SuiteCompleted events of the suite" in {
      val nested = new FailingPathFunSpec
      val outer = new Suites(new FailingSuite, nested)
      val events = runAndHaltOnFailure(outer).eventsAtOrBelow(outer, nested)
      events.headOption.exists(_.isInstanceOf[TestEvent.SuiteStarting]) shouldBe true
      events.lastOption.exists(_.isInstanceOf[TestEvent.SuiteCompleted]) shouldBe true
    }

    "are recorded before the SuiteCompleted event of the top-level suite" in {
      runAndHaltOnFailure(new Suites(new FailingSuite, new FailingPathFunSpec)).lastTestClassEvent.exists(_.isInstanceOf[TestEvent.SuiteCompleted]) shouldBe true
    }

    "do not halt the run again" in {
      runAndHaltOnFailure(new Suites(new FailingSuite, new FailingPathFunSpec)).eventLog.count(_ == TestEventLogEvent.HaltedOnFailure) shouldBe 1
    }

    "are not sent to the run's reporters" in {
      val outer = new Suites(new FailingSuite, new FailingPathFunSpec)
      runAndHaltOnFailure(outer).reportedSuites shouldBe Vector(outer.suiteId, classOf[FailingSuite].getName, classOf[FailingSuite].getName)
    }

    "are not reported if the emitter is off" in {
      val stopper = Stopper.default
      val reporter = new RecordingReporter
      val outer = new Suites(new StoppingSuite(stopper), new FailingPathFunSpec)
      run(outer, Args(reporter, stopper), None)
      Run(reporter.events, Vector.empty).reportedSuites shouldBe Vector(outer.suiteId, classOf[StoppingSuite].getName)
    }

    "do not include a test that the filter excludes" in {
      val nested = new FastAndSlowPathFunSpec
      val outer = new Suites(new FailingSuite, nested)
      runAndHaltOnFailure(outer, Filter(None, Set(Slow.name))).resultsIn(outer, nested) shouldBe Vector("is fast" -> "succeeded")
    }

    "are recorded once if the same instance is nested twice" in {
      val nested = new FailingPathFunSpec
      runAndHaltOnFailure(new Suites(new FailingSuite, nested, nested)).allResultsOf(nested) shouldBe allResults
    }

    "come from an instance with an empty config map if the suite accepts a config map" in {
      val nested = new ConfigMapWrapperSuite(classOf[ConfiguredPathFunSpec])
      val outer = new Suites(new FailingSuite, nested)
      runAndHaltOnFailure(outer).resultsIn(outer, nested) shouldBe Vector("has 0 settings" -> "succeeded")
    }

    "are not recorded again if the suite starts after the top-level suite has aborted" in {
      val distributor = new WaitingDistributor
      val nested = new FailingPathFunSpec
      val outer = new AbortingAfterDistributingSuite(nested)
      runOf(outer, distributor = _ => Some(distributor), afterSuite = () => distributor.runAll()).resultsIn(outer, nested) shouldBe allResults
    }
  }

  "If a nested path-trait suite starts while the emitter records its results" - {

    "the event log records each result once, and records that the suite completed" in {
      val distributor = new WaitingDistributor
      val lateStart = new LateStart(distributor)
      // The thread has an invocation context only once the emitter's own run of the suite has started.
      val nested = new PathFunSpecWithHooks(() => {
        if (lateStart.canStart && InvocationContext.get.isDefined) {
          lateStart.start()
          lateStart.waitUntilBlockedOrEnded()
        }
      })
      val outer = new AbortingAfterDistributingSuite(nested)
      val run = runOf(outer, distributor = _ => Some(distributor), afterSuite = () => lateStart.join())
      run.resultsIn(outer, nested) shouldBe Vector("runs first" -> "succeeded", "runs second" -> "succeeded")
      run.eventsAtOrBelow(outer, nested).lastOption.exists(_.isInstanceOf[TestEvent.SuiteCompleted]) shouldBe true
    }

    "the run's reporters are told that the suite completed" in {
      val distributor = new WaitingDistributor
      val lateStart = new LateStart(distributor)
      val lateSuiteIsReporting = new CountDownLatch(1)
      val hasOuterSuiteEnded = new AtomicBoolean
      val nested = new PathFunSpecWithHooks(() => {
        if (lateStart.canStart) {
          lateStart.start()
          lateSuiteIsReporting.await(waitLimitSeconds, TimeUnit.SECONDS)
        }
      })
      val outer = new AbortingAfterDistributingSuite(nested)
      val run = runOf(
        outer,
        distributor = _ => Some(distributor),
        afterSuite = () => lateStart.join(),
        onEvent = {
          case _: TestStarting if !lateStart.isOnRecordingThread =>
            lateSuiteIsReporting.countDown()
            waitUntil(lateStart.isRecordingBlocked || hasOuterSuiteEnded.get)
          case _: SuiteAborted if lateStart.isOnRecordingThread => hasOuterSuiteEnded.set(true)
          case _ => ()
        }
      )
      run.reported.collect {
        case completed: SuiteCompleted => completed.suiteId -> "completed"
        case aborted: SuiteAborted => aborted.suiteId -> "aborted"
      } should contain (nested.suiteId -> "completed")
    }

    "the event log shows one execution of the suite" in {
      val distributor = new WaitingDistributor
      val lateStart = new LateStart(distributor)
      val hasLateRunStarted = new CountDownLatch(1)
      // The late run creates its reporter before it registers its start, so it registers its start only after the emitter
      // has recorded the SuiteStarting event.
      val nested = new PathFunSpecWithHooks(
        onSuiteNameRead = () => {
          if (lateStart.canStart) {
            lateStart.start()
            hasLateRunStarted.await(waitLimitSeconds, TimeUnit.SECONDS)
          }
        },
        onReporterCreated = () => {
          if (!lateStart.isOnRecordingThread) {
            hasLateRunStarted.countDown()
            waitUntil(lateStart.isRecordingBlocked)
          }
        }
      )
      val outer = new AbortingAfterDistributingSuite(nested)
      runOf(outer, distributor = _ => Some(distributor), afterSuite = () => lateStart.join()).executionsOf(outer, nested) should have size 1
    }

    "the event log does not record an event that was sent before the emitter recorded the results, but not yet written" in {
      val isEventBeingEncoded = new CountDownLatch(1)
      val haveResultsBeenRecorded = new CountDownLatch(1)
      val slowToEncode = new IllegalStateException {
        override def getMessage: String = {
          isEventBeingEncoded.countDown()
          haveResultsBeenRecorded.await(waitLimitSeconds, TimeUnit.SECONDS)
          "aborts late"
        }
      }
      val nested = new FailingPathFunSpec
      val distributor = new WaitingDistributor
      val sender = new Thread(() => {
        val aborted = SuiteAborted(new Ordinal(1), "aborts late", nested.suiteName, nested.suiteId, Some(nested.getClass.getName), Some(slowToEncode))
        distributor.reportersOfWaitingSuites.foreach(_(aborted))
      })
      val outer = new AbortingAfterDistributingSuite(
        nested,
        beforeAbort = () => {
          sender.start()
          isEventBeingEncoded.await(waitLimitSeconds, TimeUnit.SECONDS)
        }
      )
      val run = runOf(
        outer,
        distributor = _ => Some(distributor),
        afterSuite = () => {
          haveResultsBeenRecorded.countDown()
          sender.join(TimeUnit.SECONDS.toMillis(waitLimitSeconds))
        }
      )
      run.resultsIn(outer, nested) shouldBe allResults
      run.eventsAtOrBelow(outer, nested).lastOption.exists(_.isInstanceOf[TestEvent.SuiteCompleted]) shouldBe true
    }
  }

  "A run of a path-trait suite does not wait for another run of the same instance if the emitter is off" in {
    val suite = new FailingPathFunSpec
    val hasSecondRunEnded = new AtomicBoolean
    val secondRun = new Thread(() => {
      suite.run(None, Args(new RecordingReporter))
      hasSecondRunEnded.set(true)
    })
    val hadSecondRunEndedDuringFirst = new AtomicBoolean
    val reporter = new Reporter {
      def apply(event: Event): Unit = {
        event match {
          case _: TestStarting if secondRun.getState == Thread.State.NEW =>
            secondRun.start()
            secondRun.join(TimeUnit.SECONDS.toMillis(waitLimitSeconds))
            hadSecondRunEndedDuringFirst.set(hasSecondRunEnded.get)
          case _ => ()
        }
      }
    }
    run(suite, Args(reporter), None)
    hadSecondRunEndedDuringFirst.get shouldBe true
  }

  "A nested path-trait suite that does not start" - {

    "has no events if the filter excludes all its tests" in {
      val nested = new SlowPathFunSpec
      val outer = new Suites(new FailingSuite, nested)
      runAndHaltOnFailure(outer, Filter(None, Set(Slow.name))).eventsAtOrBelow(outer, nested) shouldBe Vector.empty
    }

    "does not run its tests again if its outer suite creates a new instance on each call to `nestedSuites`" in {
      val testsRun = new AtomicInteger
      val testsRunBeforeStop = new AtomicInteger
      val stopper = Stopper.default
      val outer = new Suite {
        override def nestedSuites: Vector[Suite] =
          Vector(new StoppingSuite(stopper, () => testsRunBeforeStop.set(testsRun.get)), new CountingPathFunSpec(testsRun))
      }
      runOf(outer, stopper)
      testsRun.get shouldBe testsRunBeforeStop.get
    }
  }
}

private[tools] object UnstartedPathTraitSuiteSpec {

  private val waitLimitSeconds = 30L

  @DoNotDiscover
  final class StoppingSuite(stopper: Stopper, beforeStop: () => Unit = () => ()) extends AnyFunSuite {

    test("requests a stop") {
      beforeStop()
      stopper.requestStop()
    }
  }

  @DoNotDiscover
  final class AbortingSuite(nested: Suite) extends Suites(nested) {

    override protected def runNestedSuites(args: Args): Status = throw new IllegalStateException("aborts")
  }

  @DoNotDiscover
  final class AbortingAfterDistributingSuite(nested: Suite, beforeAbort: () => Unit = () => ()) extends Suites(nested) {

    override protected def runNestedSuites(args: Args): Status = {
      super.runNestedSuites(args)
      beforeAbort()
      throw new IllegalStateException("aborts")
    }
  }

  // Does not run the distributed suites until `runAll` is called. Like `ConcurrentDistributor`, it runs each suite in the
  // invocation context of the thread that distributed the suite.
  final class WaitingDistributor extends Distributor {

    private var waiting = Vector.empty[Runnable]
    private var reporters = Vector.empty[Reporter]

    def hasWaitingSuite: Boolean = waiting.nonEmpty

    def reportersOfWaitingSuites: Vector[Reporter] = reporters

    def runAll(): Unit = waiting.foreach(_.run())

    def apply(suite: Suite, args: Args): Status = {
      val status = new ScalaTestStatefulStatus
      waiting :+= InvocationContext.carriedTo(new SuiteRunner(suite, args, status))
      reporters :+= args.reporter
      status
    }

    def apply(suite: Suite, tracker: Tracker): Unit = throw new UnsupportedOperationException
  }

  @DoNotDiscover
  final class FastAndSlowPathFunSpec extends PathAnyFunSpec {

    it("is fast") {}

    it("is slow", Slow) {}
  }

  @DoNotDiscover
  final class SlowPathFunSpec extends PathAnyFunSpec {

    it("is slow", Slow) {}
  }

  @DoNotDiscover
  final class CountingPathFunSpec(testsRun: AtomicInteger) extends PathAnyFunSpec {

    override def newInstance: CountingPathFunSpec = new CountingPathFunSpec(testsRun)

    it("runs first")(testsRun.incrementAndGet())

    it("runs second")(testsRun.incrementAndGet())
  }

  @DoNotDiscover
  final class PathFunSpecWithHooks(onSuiteNameRead: () => Unit, onReporterCreated: () => Unit = () => ()) extends PathAnyFunSpec {

    override def newInstance: PathFunSpecWithHooks = new PathFunSpecWithHooks(onSuiteNameRead, onReporterCreated)

    private[scalatest] override def createCatchReporter(reporter: Reporter): Reporter = {
      onReporterCreated()
      super.createCatchReporter(reporter)
    }

    override def suiteName: String = {
      onSuiteNameRead()
      super.suiteName
    }

    it("runs first") {}

    it("runs second") {}
  }

  @DoNotDiscover
  final class ConfiguredPathFunSpec(configMap: Map[String, Any]) extends PathAnyFunSpec {

    override def newInstance: ConfiguredPathFunSpec = new ConfiguredPathFunSpec(configMap)

    it(s"has ${configMap.size} settings") {}
  }
}
