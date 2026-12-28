package org.scalatest.tools

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.scalatest.Args
import org.scalatest.ConfigMapWrapperSuite
import org.scalatest.Distributor
import org.scalatest.DoNotDiscover
import org.scalatest.Filter
import org.scalatest.ScalaTestStatefulStatus
import org.scalatest.Status
import org.scalatest.Stopper
import org.scalatest.Suite
import org.scalatest.Suites
import org.scalatest.Tracker
import org.scalatest.events.Event
import org.scalatest.events.NodeExecution
import org.scalatest.events.NodePlace
import org.scalatest.events.SuiteId
import org.scalatest.events.SuiteStarting
import org.scalatest.events.TestEvent
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestFailed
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

    def suitesToldToReporters: Vector[String] =
      reported.collect {
        case starting: SuiteStarting => starting.suiteId
        case failed: TestFailed => failed.suiteId
      }

    def eventsAtOrBelow(suites: Suite*): Vector[TestEvent] =
      placedEvents.collect { case (execution, event) if execution.node.places.startsWith(placesOf(suites)) => event }

    def resultsIn(suites: Suite*): Vector[(String, String)] =
      resultsOfTests.collect { case (places, testName, result) if places == placesOf(suites) => testName -> result }

    def resultsAnywhereOf(suite: Suite): Vector[(String, String)] = {
      val suiteId = SuiteId(suite.suiteId)
      resultsOfTests.collect { case (_ :+ NodePlace.Suite(`suiteId`, _), testName, result) => testName -> result }
    }

    private def placesOf(suites: Seq[Suite]): Vector[NodePlace] = suites.map(suite => NodePlace.Suite(SuiteId(suite.suiteId), 0)).toVector

    def lastEventOfATestClass: Option[TestEvent] = placedEvents.lastOption.map((_, event) => event)

    private def placedEvents: Vector[(NodeExecution, TestEvent)] =
      eventLog.collect { case TestEventLogEvent.ScalaTestEvent(Some(execution), event) => (execution, event) }

    private def resultsOfTests: Vector[(Vector[NodePlace], String, String)] =
      placedEvents.flatMap { (execution, event) =>
        val result = event match {
          case _: TestEvent.TestSucceeded => Some("succeeded")
          case _: TestEvent.TestFailed => Some("failed")
          case _: TestEvent.TestIgnored => Some("ignored")
          case _ => None
        }
        (execution.node.places, result) match {
          case (places :+ NodePlace.Test(testName), Some(ofTest)) => Some((places, testName.value, ofTest))
          case _ => None
        }
      }
  }

  private val everyResult = Vector(
    "fails first" -> "failed",
    "succeeds" -> "succeeded",
    "is ignored" -> "ignored",
    "in a scope fails later" -> "failed"
  )

  private def runOf(
    suite: Suite,
    stopper: Stopper = Stopper.default,
    haltsOnFailure: Boolean = false,
    filter: Filter = Filter.default,
    distributor: Args => Option[Distributor] = _ => None,
    onceTheSuiteHasEnded: () => Unit = () => ()
  ): Run = {
    val eventLog = new InMemoryEventLog
    if (haltsOnFailure) {
      eventLog.emitter.haltAtFirstFailure(stopper)
    }
    val reporter = new RecordingReporter
    val args = Args(reporter, stopper, filter)
    run(suite, args.copy(distributor = distributor(args)), Some(eventLog.emitter))
    onceTheSuiteHasEnded()
    Run(reporter.events, eventLog.lines.map(TestEventLogDecoder.decode))
  }

  private def run(suite: Suite, args: Args, emitter: Option[TestEventLogEmitter]): Unit = {
    val status = new ScalaTestStatefulStatus
    new SuiteRunner(suite, args, status, TestEventLogHandOff.none, TestEventLogEmitter.startOfTopLevelSuiteFor(emitter)).run()
    status.waitUntilCompleted()
  }

  private def haltedRunOf(suite: Suite, filter: Filter = Filter.default): Run = runOf(suite, haltsOnFailure = true, filter = filter)

  private def withOneThread[A](use: ExecutorService => A): A = {
    val thread = Executors.newSingleThreadExecutor()
    try use(thread) finally thread.shutdown()
  }

  private val pathTraits: Seq[(String, () => Suite)] = Seq(
    "PathAnyFunSpec" -> (() => new FailingPathFunSpec),
    "PathAnyFreeSpec" -> (() => new FailingPathFreeSpec)
  )

  pathTraits.foreach { (pathTrait, newSuite) =>
    s"The event log records every result of a nested suite of $pathTrait once" - {

      "if the run halts before the suite starts" in {
        val nested = newSuite()
        val outer = new Suites(new FailingSuite, nested)
        haltedRunOf(outer).resultsIn(outer, nested) shouldBe everyResult
      }

      "below a suite that does not start either" in {
        val nested = newSuite()
        val between = new Suites(nested)
        val outer = new Suites(new FailingSuite, between)
        haltedRunOf(outer).resultsIn(outer, between, nested) shouldBe everyResult
      }

      "if the suite is distributed" in {
        val nested = newSuite()
        val outer = new Suites(new FailingSuite, nested)
        val run = withOneThread(thread => runOf(outer, haltsOnFailure = true, distributor = args => Some(new ConcurrentDistributor(args, thread))))
        run.resultsIn(outer, nested) shouldBe everyResult
      }

      "if another suite requests a stop before the suite starts" in {
        val stopper = Stopper.default
        val nested = newSuite()
        val outer = new Suites(new StoppingSuite(stopper), nested)
        runOf(outer, stopper).resultsIn(outer, nested) shouldBe everyResult
      }

      "if the suite around it aborts before the suite starts" in {
        val nested = newSuite()
        val outer = new AbortingSuite(nested)
        runOf(outer).resultsIn(outer, nested) shouldBe everyResult
      }

      "if the suite starts" in {
        val nested = newSuite()
        val outer = new Suites(nested, new FailingSuite)
        haltedRunOf(outer).resultsIn(outer, nested) shouldBe everyResult
      }
    }
  }

  "The results of a nested path-trait suite that does not start" - {

    "are recorded between an event that opens the suite and one that closes it" in {
      val nested = new FailingPathFunSpec
      val outer = new Suites(new FailingSuite, nested)
      val events = haltedRunOf(outer).eventsAtOrBelow(outer, nested)
      events.headOption.exists(_.isInstanceOf[TestEvent.SuiteStarting]) shouldBe true
      events.lastOption.exists(_.isInstanceOf[TestEvent.SuiteCompleted]) shouldBe true
    }

    "are recorded before the event that closes the top-level suite" in {
      haltedRunOf(new Suites(new FailingSuite, new FailingPathFunSpec)).lastEventOfATestClass.exists(_.isInstanceOf[TestEvent.SuiteCompleted]) shouldBe true
    }

    "do not halt the run again" in {
      haltedRunOf(new Suites(new FailingSuite, new FailingPathFunSpec)).eventLog.count(_ == TestEventLogEvent.HaltedOnFailure) shouldBe 1
    }

    "do not reach the run's reporters" in {
      val outer = new Suites(new FailingSuite, new FailingPathFunSpec)
      haltedRunOf(outer).suitesToldToReporters shouldBe Vector(outer.suiteId, classOf[FailingSuite].getName, classOf[FailingSuite].getName)
    }

    "are reported to nobody with the emitter off" in {
      val stopper = Stopper.default
      val reporter = new RecordingReporter
      val outer = new Suites(new StoppingSuite(stopper), new FailingPathFunSpec)
      run(outer, Args(reporter, stopper), None)
      Run(reporter.events, Vector.empty).suitesToldToReporters shouldBe Vector(outer.suiteId, classOf[StoppingSuite].getName)
    }

    "leave out a test that the filter leaves out" in {
      val nested = new FastAndSlowPathFunSpec
      val outer = new Suites(new FailingSuite, nested)
      haltedRunOf(outer, Filter(None, Set(Slow.name))).resultsIn(outer, nested) shouldBe Vector("is fast" -> "succeeded")
    }

    "are recorded once if one instance is nested twice" in {
      val nested = new FailingPathFunSpec
      haltedRunOf(new Suites(new FailingSuite, nested, nested)).resultsAnywhereOf(nested) shouldBe everyResult
    }

    "are those of the instance with an empty config map if the suite takes a config map" in {
      val nested = new ConfigMapWrapperSuite(classOf[ConfiguredPathFunSpec])
      val outer = new Suites(new FailingSuite, nested)
      haltedRunOf(outer).resultsIn(outer, nested) shouldBe Vector("has 0 settings" -> "succeeded")
    }

    "are not recorded again if the suite starts after the top-level suite has aborted" in {
      val waiting = new WaitingDistributor
      val nested = new FailingPathFunSpec
      val outer = new AbortingOnceItHasDistributed(nested)
      runOf(outer, distributor = _ => Some(waiting), onceTheSuiteHasEnded = () => waiting.runAll()).resultsIn(outer, nested) shouldBe everyResult
    }
  }

  "A nested path-trait suite that does not start" - {

    "has no event if the filter leaves out all its tests" in {
      val nested = new SlowPathFunSpec
      val outer = new Suites(new FailingSuite, nested)
      haltedRunOf(outer, Filter(None, Set(Slow.name))).eventsAtOrBelow(outer, nested) shouldBe Vector.empty
    }

    "runs no test again if the suite around it makes a new instance each time it is asked for its nested suites" in {
      val testsRun = new AtomicInteger
      val testsRunAtTheStop = new AtomicInteger
      val stopper = Stopper.default
      val outer = new Suite {
        override def nestedSuites: Vector[Suite] =
          Vector(new StoppingSuite(stopper, () => testsRunAtTheStop.set(testsRun.get)), new CountingPathFunSpec(testsRun))
      }
      runOf(outer, stopper)
      testsRun.get shouldBe testsRunAtTheStop.get
    }
  }
}

private[tools] object UnstartedPathTraitSuiteSpec {

  @DoNotDiscover
  final class StoppingSuite(stopper: Stopper, asItStops: () => Unit = () => ()) extends AnyFunSuite {

    test("requests a stop") {
      asItStops()
      stopper.requestStop()
    }
  }

  @DoNotDiscover
  final class AbortingSuite(nested: Suite) extends Suites(nested) {

    override protected def runNestedSuites(args: Args): Status = throw new IllegalStateException("aborts")
  }

  @DoNotDiscover
  final class AbortingOnceItHasDistributed(nested: Suite) extends Suites(nested) {

    override protected def runNestedSuites(args: Args): Status = {
      super.runNestedSuites(args)
      throw new IllegalStateException("aborts")
    }
  }

  // Runs what it was given only once it is told to.
  final class WaitingDistributor extends Distributor {

    private var waiting = Vector.empty[SuiteRunner]

    def runAll(): Unit = waiting.foreach(_.run())

    def apply(suite: Suite, args: Args): Status = {
      val status = new ScalaTestStatefulStatus
      waiting :+= new SuiteRunner(suite, args, status)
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
  final class ConfiguredPathFunSpec(configMap: Map[String, Any]) extends PathAnyFunSpec {

    override def newInstance: ConfiguredPathFunSpec = new ConfiguredPathFunSpec(configMap)

    it(s"has ${configMap.size} settings") {}
  }
}
