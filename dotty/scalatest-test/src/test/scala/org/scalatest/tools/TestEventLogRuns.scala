package org.scalatest.tools

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.net.URLClassLoader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.scalatest.Args
import org.scalatest.Assertions
import org.scalatest.ConfigMap
import org.scalatest.DispatchReporter
import org.scalatest.Filter
import org.scalatest.GivenWhenThen
import org.scalatest.Reporter
import org.scalatest.Resources
import org.scalatest.ScalaTestStatefulStatus
import org.scalatest.Stopper
import org.scalatest.Suite
import org.scalatest.Tracker
import org.scalatest.arguments.TestEventLogFileArgument
import org.scalatest.events.Event
import org.scalatest.events.BuiltEvent
import org.scalatest.events.DiscoveryCompleted
import org.scalatest.events.DiscoveryStarting
import org.scalatest.events.Ordinal
import org.scalatest.events.RunAborted
import org.scalatest.events.RunCompleted
import org.scalatest.events.RunStarting
import org.scalatest.events.RunStopped
import org.scalatest.events.StructureNode
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEncoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestRunBuilder
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpecLike
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.Millis
import org.scalatest.time.Seconds
import org.scalatest.time.Span
import sbt.testing.EventHandler
import sbt.testing.Logger
import sbt.testing.NestedSuiteSelector
import sbt.testing.Runner as SbtRunner
import sbt.testing.Selector
import sbt.testing.SubclassFingerprint
import sbt.testing.SuiteSelector
import sbt.testing.TaskDef
import scala.jdk.CollectionConverters.*
import scala.util.Try

private[tools] enum Launch(val named: String) {
  case ByFramework extends Launch("a build tool")
  case ByRunner extends Launch("the command-line runner")
}

private[tools] final class RecordingLogger extends Logger {
  private var received = Vector.empty[String]
  def lines: Vector[String] = synchronized(received)
  private def record(line: String): Unit = synchronized { received :+= line }
  def ansiCodesSupported(): Boolean = false
  def error(message: String): Unit = record(message)
  def warn(message: String): Unit = record(message)
  def info(message: String): Unit = record(message)
  def debug(message: String): Unit = record(message)
  def trace(throwable: Throwable): Unit = record(String.valueOf(throwable))
}

final class RunRecordingReporter extends Reporter {
  // The recording current when the run constructs this reporter, so a run that times out and outlives its recording
  // cannot write into a later one.
  private val recording = RunRecordingReporter.current.get
  def apply(event: Event): Unit = recording.add(event)
}

object RunRecordingReporter {

  private val current = new AtomicReference(new ConcurrentLinkedQueue[Event])

  def eventsReportedIn(launch: => Unit): Vector[Event] = eventsReportedAlongside(launch)._1

  def eventsReportedAlongside[A](launch: => A): (Vector[Event], A) = synchronized {
    // Specs run in parallel, so every run given a RunRecordingReporter must be launched here: one launched elsewhere
    // records into whichever caller's recording is current.
    val recording = new ConcurrentLinkedQueue[Event]
    current.set(recording)
    val launched = launch
    (recording.asScala.toVector, launched)
  }
}

private[tools] object EventLogLines {

  def of(eventLogText: String): Vector[String] = {
    require(eventLogText.endsWith("\n"), s"the event log's last line is not ended: $eventLogText")
    eventLogText.split('\n').toVector
  }
}

private[tools] final class InMemoryEventLog {
  private val closed = new AtomicBoolean
  private val written = new ByteArrayOutputStream {
    override def close(): Unit = closed.set(true)
  }
  written.write(TestEventLogEncoder.runStarted(InMemoryEventLog.startedBy.pid, InMemoryEventLog.startedBy.startTime.toString).getBytes(StandardCharsets.UTF_8))

  val emitter: TestEventLogEmitter = TestEventLogEmitter.appendingTo(written)

  def lines: Vector[String] = EventLogLines.of(new String(written.toByteArray, StandardCharsets.UTF_8))

  def isClosed: Boolean = closed.get
}

private[tools] object InMemoryEventLog {

  val startedBy: ProcessIdentity = ProcessIdentity(1L, Instant.parse("2026-01-02T03:04:05.678Z"))
}

// Starts as TestEventLogEmitter.startedIfGiven does, but in memory and only for the given event log file.
private[tools] final class InMemoryEventLogToStart(eventLogFile: Path) {
  private val started = new AtomicReference[Option[InMemoryEventLog]](None)

  val start: Option[String] => Option[TestEventLogEmitter] = {
    case None => None
    case Some(startedFile) if startedFile == eventLogFile.toString =>
      val eventLog = new InMemoryEventLog
      started.set(Some(eventLog))
      Some(eventLog.emitter)
    case Some(startedFile) =>
      Assertions.fail(s"the run started the event log file $startedFile, but this in-memory event log stands only for $eventLogFile")
  }

  def wasStarted: Boolean = started.get.isDefined

  def isClosed: Boolean = started.get.exists(_.isClosed)

  def lines: Vector[String] = started.get.fold(Vector.empty)(_.lines)
}

private[tools] sealed trait InMemoryRun {
  def eventLogLines: Option[Vector[String]]
  def reported: Vector[Event]
}

private[tools] final case class DispatchReporterRun(eventLogLines: Option[Vector[String]], reported: Vector[Event]) extends InMemoryRun

private[tools] final case class ScalaTestRunnerRun(eventLogLines: Option[Vector[String]], reported: Vector[Event], summary: String) extends InMemoryRun

private[tools] final case class ScalaTestRunnerRunWhoseTaskMayThrow(
  eventLogLines: Option[Vector[String]],
  reported: Vector[Event],
  thrownByTask: Option[Throwable]
) extends InMemoryRun

private[tools] final case class RunDriver(
  launcher: String,
  arguments: List[String],
  reportedWithoutTheArgument: () => Vector[Event],
  eventLogWithTheArgument: () => Vector[String]
)

private[tools] final case class JvmOutput(stdout: Vector[String], stderr: Vector[String])

object FrameworkRunInItsOwnJvm extends Assertions with TestEventLogRuns {

  def main(arguments: Array[String]): Unit = launched(Launch.ByFramework, arguments.head, arguments.tail.toSeq)
}

private[tools] trait TestEventLogRuns { this: Assertions =>

  protected val runTimeLimitSeconds = 120L

  protected def built(notation: String): Vector[BuiltEvent] =
    TestRunBuilder.build(TestRunPart.Events(notation)).events

  protected def decoded(lines: Seq[String]): Vector[TestEventLogEvent] = lines.toVector.map(TestEventLogDecoder.decode)

  protected def classNamesGivenTo(suiteName: String, events: Seq[TestEventLogEvent]): Vector[String] =
    events.toVector
      .collect { case TestEventLogEvent.Structure(nodes) => nodes }
      .flatMap(_.collect { case suite: StructureNode.Suite if suite.name == suiteName => suite.className.value })

  protected def thisProcess: ProcessIdentity = {
    try {
      ProcessIdentity.current
    } catch {
      case unreadable: IllegalStateException => cancel(s"an emitter needs this process's PID and start time: ${unreadable.getMessage}")
    }
  }

  protected def runnerArgument(eventLogFile: Path): Seq[String] = TestEventLogFileArgument(eventLogFile.toString).args

  protected def runnerRun(arguments: Seq[String]): Boolean =
    onThreadOfRun(Runner.run(arguments.toArray))

  protected def runnerRunStartingEventLogWith(
    arguments: Seq[String],
    startEventLogIfGiven: Option[String] => Option[TestEventLogEmitter],
    readRunAgainFile: String => List[Memento] = noRunAgainFileToRead
  ): Boolean =
    onThreadOfRun(Runner.run(arguments.toArray, startEventLogIfGiven, readRunAgainFile))

  protected val noRunAgainFileToRead: String => List[Memento] =
    fileName => fail(s"the run was given no file of suites to run again, yet read $fileName")

  private def onThreadOfRun(runOfRunner: => Boolean): Boolean = {
    val outcome = new AtomicReference[Option[Either[Throwable, Boolean]]](None)
    val run = new Thread(
      () => {
        outcome.set(Some(try Right(runOfRunner) catch { case thrown: Throwable => Left(thrown) }))
      },
      "runs Runner.run"
    )
    // A run that times out is left running. It constructed its reporters before it ran a suite, so a RunRecordingReporter
    // it was given records only into the recording that has ended.
    run.setDaemon(true)
    run.start()
    run.join(TimeUnit.SECONDS.toMillis(runTimeLimitSeconds))
    outcome.get match {
      case Some(Right(allTestsPassed)) => allTestsPassed
      case Some(Left(thrown)) => throw thrown
      case None =>
        run.interrupt()
        // Runner.run blocks while a graphic reporter's window is open.
        java.awt.Window.getWindows.foreach(_.dispose())
        fail(s"Runner.run did not return within $runTimeLimitSeconds seconds")
    }
  }

  protected def runpathOf(folder: File): String = folder.getPath.replace(" ", "\\ ")

  protected def testClassesRunpath: String =
    runpathOf(new File(classOf[samples.SqrtPropSpec].getProtectionDomain.getCodeSource.getLocation.toURI))

  protected def frameworkRunner(arguments: Seq[String], remoteArguments: Seq[String] = Nil): SbtRunner =
    new Framework().runner(arguments.toArray, remoteArguments.toArray, getClass.getClassLoader)

  protected def frameworkRunnerStartingEventLogWith(arguments: Seq[String], startEventLogIfGiven: Option[String] => Option[TestEventLogEmitter]): SbtRunner =
    new Framework().runner(arguments.toArray, Array.empty, getClass.getClassLoader, startEventLogIfGiven)

  protected val subclassFingerprint: SubclassFingerprint =
    new Framework().fingerprints.collectFirst { case subclass: SubclassFingerprint => subclass }.get

  protected def execute(runner: SbtRunner, suiteClassName: String, eventHandler: EventHandler, logger: Logger): Unit =
    execute(runner, suiteClassName, explicitlySpecified = true, eventHandler, logger)

  protected def execute(
    runner: SbtRunner,
    suiteClassName: String,
    explicitlySpecified: Boolean,
    eventHandler: EventHandler,
    logger: Logger
  ): Unit = {
    var tasks = runner.tasks(Array(new TaskDef(suiteClassName, subclassFingerprint, explicitlySpecified, Array[Selector](new SuiteSelector)))).toList
    while (tasks.nonEmpty) {
      tasks = tasks.head.execute(eventHandler, Array(logger)).toList ::: tasks.tail
    }
  }

  protected def executeInOrder(runner: SbtRunner, suiteClassNames: Seq[String], nestedSuiteIds: Seq[String] = Nil): Unit = {
    // Framework, given a suite by name, runs none of the tests of the suites it nests unless the task also selects their suite IDs.
    val selectors = Array[Selector](new SuiteSelector) ++ nestedSuiteIds.map(suiteId => new NestedSuiteSelector(suiteId))
    // All of the run's tasks are created before any executes, as sbt creates them.
    val tasks = runner.tasks(suiteClassNames.map(suiteClassName => new TaskDef(suiteClassName, subclassFingerprint, true, selectors)).toArray)
    tasks.foreach(_.execute(_ => (), Array(new RecordingLogger)))
  }

  protected def execute(runner: SbtRunner, suiteClassName: String, logger: Logger): Unit = execute(runner, suiteClassName, _ => (), logger)

  protected def eventLogOfFrameworkRun(arguments: Seq[String])(executeTasks: SbtRunner => Unit): Vector[TestEventLogEvent] = {
    val eventLogFile = Paths.get("events.log")
    val eventLog = new InMemoryEventLogToStart(eventLogFile)
    summaryAfterExecuting(frameworkRunnerStartingEventLogWith(runnerArgument(eventLogFile) ++ arguments, eventLog.start))(executeTasks)
    decoded(eventLog.lines)
  }

  protected def frameworkRunSummary(arguments: Seq[String])(executeTasks: SbtRunner => Unit): String =
    summaryAfterExecuting(frameworkRunner(arguments))(executeTasks)

  protected def summaryAfterExecuting(runner: SbtRunner)(executeTasks: SbtRunner => Unit): String = {
    val executed = Try(executeTasks(runner))
    val summary = runner.done()
    executed.get
    summary
  }

  private val testSortingReporterTimeout = Span(Suite.defaultTestSortingReporterTimeoutInSeconds, Seconds)

  private val frameworksSlowpokeConfigWhenDetectionIsOff = SlowpokeConfig(60000L, 60000L)

  private def inMemoryRunThroughDispatchReporter(withEventLog: Boolean)(
    run: (DispatchReporter, Event => Unit, Option[TestEventLogEmitter]) => Unit
  ): DispatchReporterRun = {
    val eventLog = Option.when(withEventLog)(new InMemoryEventLog)
    val emitter = eventLog.map(_.emitter)
    val reporter = new RecordingReporter
    TestEventLogEmitter.endedAfter(emitter) {
      val dispatch = new DispatchReporter(List(reporter))
      val handOffToTestEventLog = TestEventLogEmitter.handOffTo(emitter)
      dispatch.registerTestEventLogHandOff(handOffToTestEventLog)
      run(dispatch, handOffToTestEventLog, emitter)
    }
    DispatchReporterRun(eventLog.map(_.lines), reporter.events)
  }

  // Sends a run event as Runner.doRunRunRunDaDoRunRun and Framework#ScalaTestRunner do. Framework counts the run's summary
  // itself; here, as in Runner, the DispatchReporter adds it to the run's last event before handing that event to the event log.
  private def sendRunEvent(dispatch: DispatchReporter, handOffToTestEventLog: Event => Unit)(event: Event): Unit = {
    if (TestEventLogHandOff.isHandedOffByDispatchReporter(event)) {
      dispatch.reportAndHandOff(event)
    } else {
      handOffToTestEventLog(event)
      dispatch(event)
    }
  }

  protected def runThroughSuiteRunner(
    suite: Suite,
    withEventLog: Boolean,
    filter: Filter = Filter.default,
    configMap: ConfigMap = ConfigMap.empty
  ): DispatchReporterRun = {
    inMemoryRunThroughDispatchReporter(withEventLog) { (dispatch, handOffToTestEventLog, emitter) =>
      val sendRunEvent = this.sendRunEvent(dispatch, handOffToTestEventLog)
      val tracker = new Tracker
      // Framework shares one Stopper between a run's suites only when it has an emitter.
      val runStopper = emitter.map(_ => Stopper.default)
      // Framework reports a run's suite events through a SuiteSortingReporter, which holds a nested suite's events back
      // until the suite nesting it completes and passes on none of a suite that sent it no SuiteStarting.
      val suiteSorter = new SuiteSortingReporter(dispatch, Span(testSortingReporterTimeout.millisPart, Millis), System.err)
      val runStartTime = System.currentTimeMillis
      try {
        sendRunEvent(RunStarting(tracker.nextOrdinal(), 0, configMap))
        val status = new ScalaTestStatefulStatus
        val args = Args(suiteSorter, runStopper.getOrElse(Stopper.default), filter, configMap, tracker = tracker, distributedSuiteSorter = Some(suiteSorter))
        new SuiteRunner(suite, args, status, TestEventLogHandOff.none, TestEventLogEmitter.startOfTopLevelSuiteFor(emitter)).run()
        status.waitUntilCompleted()
        val duration = Some(System.currentTimeMillis - runStartTime)
        sendRunEvent(
          if (runStopper.exists(_.stopRequested)) RunStopped(tracker.nextOrdinal(), duration)
          else RunCompleted(tracker.nextOrdinal(), duration)
        )
      } finally {
        dispatch.dispatchDisposeAndWaitUntilDone()
      }
    }
  }

  protected def eventLogLinesOf(run: InMemoryRun): Vector[String] = run.eventLogLines.getOrElse(fail("the run kept no event log"))

  private def argumentsGiving(configMap: ConfigMap): List[String] = configMap.toList.map((key, value) => s"-D$key=$value")

  protected def argumentsExcluding(excludedTag: Option[String]): List[String] = excludedTag.toList.flatMap(tag => List("-l", tag))

  protected def filterExcluding(excludedTag: Option[String]): Filter = Filter(None, excludedTag.toSet)

  protected def newSuiteOf(suiteClassName: String): Suite =
    getClass.getClassLoader.loadClass(suiteClassName).getDeclaredConstructor().newInstance().asInstanceOf[Suite]

  private def driverOfInMemoryRun(launcher: String, arguments: List[String])(run: Boolean => InMemoryRun): RunDriver =
    RunDriver(launcher, arguments, () => run(false).reported, () => eventLogLinesOf(run(true)))

  protected def driverRunningThroughSuiteRunner(
    newSuite: => Suite,
    excludedTag: Option[String] = None,
    configMap: ConfigMap = ConfigMap.empty
  ): RunDriver =
    driverOfInMemoryRun(Launch.ByFramework.named, argumentsExcluding(excludedTag) ++ argumentsGiving(configMap)) { withEventLog =>
      runThroughSuiteRunner(newSuite, withEventLog, filterExcluding(excludedTag), configMap)
    }

  protected def driverRunningByScalaTestRunner(
    suiteClassName: String,
    configMap: ConfigMap = ConfigMap.empty,
    nestedSuiteIds: Seq[String] = Nil
  ): RunDriver =
    driverOfInMemoryRun(Launch.ByFramework.named, argumentsGiving(configMap)) { withEventLog =>
      runByScalaTestRunner(List(suiteClassName), withEventLog, configMap, nestedSuiteIds = nestedSuiteIds)
    }

  protected def driverRunningByDoRunRunRunDaDoRunRun(
    suiteClassName: String,
    configMap: ConfigMap = ConfigMap.empty,
    parallelThreadCount: Option[Int] = None
  ): RunDriver =
    driverOfInMemoryRun(Launch.ByRunner.named, argumentsGiving(configMap) ++ parallelThreadCount.map(threads => s"-P$threads")) { withEventLog =>
      runByDoRunRunRunDaDoRunRun(List(suiteClassName), withEventLog, configMap, parallelThreadCount = parallelThreadCount)
    }

  protected def driverRunningThroughDiscoverySuite(suiteClassNames: Set[String]): RunDriver =
    driverOfInMemoryRun(Launch.ByRunner.named, Nil) { withEventLog =>
      runThroughDiscoverySuite(suiteClassNames, withEventLog)
    }

  protected def driverOf(launch: Launch, suiteClassName: String): RunDriver = {
    launch match {
      case Launch.ByFramework => driverRunningByScalaTestRunner(suiteClassName)
      case Launch.ByRunner => driverRunningByDoRunRunRunDaDoRunRun(suiteClassName)
    }
  }

  protected def eventsReportedByScalaTestRunnerAlongside[A](
    emitter: Option[TestEventLogEmitter],
    configMap: ConfigMap = ConfigMap.empty,
    slowpokeDetection: Option[SlowpokeConfig] = None
  )(use: Framework#ScalaTestRunner => A): (Vector[Event], A) = {
    val slowpokeConfig = slowpokeDetection.getOrElse(frameworksSlowpokeConfigWhenDetectionIsOff)
    RunRecordingReporter.eventsReportedAlongside {
      val framework = new Framework
      use(new framework.ScalaTestRunner(
        runArgs = Array.empty,
        loader = getClass.getClassLoader,
        tagsToInclude = Set.empty,
        tagsToExclude = Set.empty,
        membersOnly = Nil,
        wildcard = Nil,
        autoSelectors = Nil,
        selectorsOfSuites = Map.empty,
        configMap = configMap,
        repConfig = new ReporterConfigurations(
          None, Nil, Nil, Nil, None, None, Nil, List(CustomReporterConfiguration(Set.empty, classOf[RunRecordingReporter].getName)), Nil, Nil
        ),
        useSbtLogInfoReporter = false,
        presentAllDurations = false,
        presentInColor = false,
        presentShortStackTraces = false,
        presentFullStackTraces = false,
        presentUnformatted = false,
        presentReminder = false,
        presentReminderWithShortStackTraces = false,
        presentReminderWithFullStackTraces = false,
        presentReminderWithoutCanceledTests = false,
        presentFilePathname = false,
        presentJson = false,
        configSet = Set.empty,
        detectSlowpokes = slowpokeDetection.isDefined,
        slowpokeDetectionDelay = slowpokeConfig.delayInMillis,
        slowpokeDetectionPeriod = slowpokeConfig.periodInMillis,
        concurrentConfig = ConcurrentConfig(0, false),
        testSortingReporterTimeout = testSortingReporterTimeout,
        testEventLogEmitter = emitter,
        shouldHaltOnFailure = false
      ))
    }
  }

  protected def runByScalaTestRunner(
    suiteClassNames: Seq[String],
    withEventLog: Boolean,
    configMap: ConfigMap = ConfigMap.empty,
    slowpokeDetection: Option[SlowpokeConfig] = None,
    nestedSuiteIds: Seq[String] = Nil
  ): ScalaTestRunnerRun = {
    val eventLog = Option.when(withEventLog)(new InMemoryEventLog)
    val (reported, summary) =
      eventsReportedByScalaTestRunnerAlongside(eventLog.map(_.emitter), configMap, slowpokeDetection) { runner =>
        summaryAfterExecuting(runner)(executeInOrder(_, suiteClassNames, nestedSuiteIds))
      }
    ScalaTestRunnerRun(eventLog.map(_.lines), reported, summary)
  }

  protected def runByScalaTestRunnerWhoseTaskMayThrow(
    suiteClassName: String,
    withEventLog: Boolean,
    eventHandler: EventHandler = _ => ()
  ): ScalaTestRunnerRunWhoseTaskMayThrow = {
    val eventLog = Option.when(withEventLog)(new InMemoryEventLog)
    val (reported, thrownByTask) = eventsReportedByScalaTestRunnerAlongside(eventLog.map(_.emitter)) { runner =>
      try Try(execute(runner, suiteClassName, eventHandler, new RecordingLogger)).failed.toOption
      finally runner.done()
    }
    ScalaTestRunnerRunWhoseTaskMayThrow(eventLog.map(_.lines), reported, thrownByTask)
  }

  protected def runByDoRunRunRunDaDoRunRun(
    suiteClassNames: Seq[String],
    withEventLog: Boolean,
    configMap: ConfigMap = ConfigMap.empty,
    parallelThreadCount: Option[Int] = None
  ): DispatchReporterRun = {
    // Wired as Runner.run wires it.
    inMemoryRunThroughDispatchReporter(withEventLog) { (dispatch, handOffToTestEventLog, emitter) =>
      Runner.doRunRunRunDaDoRunRun(
        dispatch = dispatch,
        suitesList = suiteClassNames.toList.map(suiteClassName => SuiteParam(suiteClassName, Array.empty, Array.empty, Array.empty)),
        agains = Nil,
        testSpecs = Nil,
        junitsList = Nil,
        stopper = Stopper.default,
        tagsToIncludeSet = Set.empty,
        tagsToExcludeSet = Set.empty,
        configMap = configMap,
        concurrent = parallelThreadCount.isDefined,
        membersOnlyList = Nil,
        wildcardList = Nil,
        testNGList = Nil,
        runpath = Nil,
        loader = getClass.getClassLoader,
        doneListener = new RunDoneListener {},
        runStamp = 1,
        concurrentConfig = ConcurrentConfig(parallelThreadCount.getOrElse(0), false),
        suffixes = None,
        chosenStyleSet = Set.empty,
        testSortingReporterTimeout = testSortingReporterTimeout,
        handOffToTestEventLog = handOffToTestEventLog,
        startOfTopLevelSuite = TestEventLogEmitter.startOfTopLevelSuiteFor(emitter),
        readRunAgainFile = noRunAgainFileToRead
      )
    }
  }

  // Runs the suites through one DiscoverySuite built from their class names, as Runner.doRunRunRunDaDoRunRun runs what it
  // discovers on a runpath when given no suite by name. The wiring is copied from doRunRunRunDaDoRunRun by hand, without
  // its stop handling, so only a Runner.run that discovers a real runpath shows that doRunRunRunDaDoRunRun still wires a
  // DiscoverySuite this way.
  protected def runThroughDiscoverySuite(
    suiteClassNames: Set[String],
    withEventLog: Boolean,
    parallelThreadCount: Option[Int] = None
  ): DispatchReporterRun = {
    inMemoryRunThroughDispatchReporter(withEventLog) { (dispatch, handOffToTestEventLog, emitter) =>
      val sendRunEvent = this.sendRunEvent(dispatch, handOffToTestEventLog)
      val tracker = new Tracker(new Ordinal(1))
      val stopper = Stopper.default
      // The filter Runner builds when it is given no -l.
      val filter = Filter(None, Set.empty)
      val configMap = ConfigMap.empty
      val runStartTime = System.currentTimeMillis
      try {
        val discoveryStartTime = System.currentTimeMillis
        sendRunEvent(DiscoveryStarting(tracker.nextOrdinal(), configMap))
        val discoverySuite = new DiscoverySuite("", suiteClassNames, true, getClass.getClassLoader, TestEventLogEmitter.startOfTopLevelSuiteFor(emitter))
        sendRunEvent(DiscoveryCompleted(tracker.nextOrdinal(), Some(System.currentTimeMillis - discoveryStartTime)))
        sendRunEvent(RunStarting(tracker.nextOrdinal(), discoverySuite.expectedTestCount(filter), configMap))
        parallelThreadCount match {
          case None =>
            val status = new ScalaTestStatefulStatus
            new SuiteRunner(discoverySuite, Args(dispatch, stopper, filter, configMap, tracker = tracker), status, handOffToTestEventLog, TestEventLogHandOff.startWithoutEventLog).run()
            status.waitUntilCompleted()
          case Some(threads) =>
            val pool = Executors.newFixedThreadPool(threads)
            try {
              val distributor = new ConcurrentDistributor(Args(dispatch, stopper, filter, configMap, tracker = tracker), pool)
              val runArgs = Args(dispatch, stopper, filter, configMap, Some(distributor), tracker.nextTracker())
              val status = distributor.apply(discoverySuite, runArgs, handOffToTestEventLog, TestEventLogHandOff.startWithoutEventLog)
              distributor.waitUntilDone()
              status.waitUntilCompleted()
            } finally {
              pool.shutdown()
            }
        }
        sendRunEvent(RunCompleted(tracker.nextOrdinal(), Some(System.currentTimeMillis - runStartTime)))
      } catch {
        case thrown: Throwable =>
          sendRunEvent(RunAborted(tracker.nextOrdinal(), Resources.bigProblems(thrown), Some(thrown), Some(System.currentTimeMillis - runStartTime)))
      } finally {
        dispatch.dispatchDisposeAndWaitUntilDone()
      }
    }
  }

  // Writes only the suite's structure, so the log holds the run's start and that structure alone.
  protected def structureLogOf(suite: Suite, filter: Filter = Filter.default): Vector[String] = {
    val eventLog = new InMemoryEventLog
    eventLog.emitter.addTopLevelSuite(SuiteStructure.read(suite, filter))
    eventLog.lines
  }

  protected def launched(launch: Launch, suiteClassName: String, arguments: Seq[String]): Unit = {
    launch match {
      case Launch.ByFramework =>
        frameworkRunSummary(arguments)(execute(_, suiteClassName, new RecordingLogger))
      case Launch.ByRunner =>
        runnerRun(List("-R", testClassesRunpath, "-s", suiteClassName) ++ arguments)
    }
  }

  protected def eventsReportedWhenLaunched(launch: Launch, suiteClassName: String, arguments: Seq[String]): Vector[Event] =
    RunRecordingReporter.eventsReportedIn(launched(launch, suiteClassName, arguments ++ List("-C", classOf[RunRecordingReporter].getName)))

  private def classpathOf(loader: Option[ClassLoader]): List[URL] = {
    loader match {
      case None => Nil
      case Some(ofUrls: URLClassLoader) => ofUrls.getURLs.toList ::: classpathOf(Option(ofUrls.getParent))
      case Some(other) => classpathOf(Option(other.getParent))
    }
  }

  protected def outputOfFrameworkRunInItsOwnJvm(suiteClassName: String, arguments: Seq[String], folder: Path): JvmOutput =
    outputOfItsOwnJvm(FrameworkRunInItsOwnJvm.getClass.getName.stripSuffix("$"), suiteClassName +: arguments, folder)

  protected def outputOfItsOwnJvm(mainClassName: String, arguments: Seq[String], folder: Path): JvmOutput = {
    val classpath =
      (classpathOf(Option(getClass.getClassLoader)).map(url => Paths.get(url.toURI).toString) ++
        System.getProperty("java.class.path").split(File.pathSeparator)).distinct.mkString(File.pathSeparator)
    val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString
    val stdout = folder.resolve("stdout.txt")
    val stderr = folder.resolve("stderr.txt")
    val command = List(java, "-cp", classpath, mainClassName) ++ arguments
    val jvm = new ProcessBuilder(command.asJava).redirectOutput(stdout.toFile).redirectError(stderr.toFile).start()
    def linesOf(file: Path): Vector[String] = new String(Files.readAllBytes(file), StandardCharsets.UTF_8).linesIterator.toVector
    try {
      if (!jvm.waitFor(runTimeLimitSeconds, TimeUnit.SECONDS)) {
        fail(s"the JVM did not end within $runTimeLimitSeconds seconds")
      }
      if (jvm.exitValue != 0) {
        fail(s"the JVM ended with exit code ${jvm.exitValue}, having written to stderr:\n${linesOf(stderr).mkString("\n")}")
      }
    } finally {
      jvm.destroyForcibly()
      jvm.waitFor(runTimeLimitSeconds, TimeUnit.SECONDS)
    }
    JvmOutput(linesOf(stdout), linesOf(stderr))
  }

  protected def withRunpathOf[A](folder: Path, classFiles: Seq[String])(body: String => A): A = {
    // Discovery reads every class of a runpath, so the runpath holds nothing but the given class files.
    classFiles.foreach { classFile =>
      val copy = folder.resolve(classFile)
      Files.createDirectories(copy.getParent)
      val source = getClass.getClassLoader.getResourceAsStream(classFile)
      try Files.copy(source, copy) finally source.close()
    }
    body(runpathOf(folder.toFile))
  }
}

private[tools] trait TestEventLogRunScenarios extends AnyFeatureSpecLike with GivenWhenThen with Matchers with TestEventLogRuns {

  protected def scenarioOfARun(scenario: String, suite: String, run: RunDriver, reported: => Vector[String], alsoGiven: List[String] = Nil)(
    thenTheEventLog: Vector[String] => Unit
  ): Unit = {
    Scenario(scenario) {
      val reportedInOrder = reported
      Given(suite)
      alsoGiven.foreach(step => And(step))
      When(s"${run.launcher} runs it without the runner argument")
      val reportedWithoutTheArgument = ReportedEvents.of(run.reportedWithoutTheArgument())

      Then(ReportersAreTold.inOrder(reportedInOrder))
      reportedWithoutTheArgument shouldBe reportedInOrder

      When(s"${run.launcher} runs it with ${("the runner argument" :: run.arguments).mkString(" and ")}")
      thenTheEventLog(run.eventLogWithTheArgument())
    }
  }

  protected def scenarioOfADiscoveryRun(scenario: String, runpath: String, suiteClassName: String, reported: Vector[String])(
    andTheEventLog: Vector[String] => Unit
  ): Unit = {
    Scenario(scenario) {
      Given(runpath)
      val discovery = driverRunningThroughDiscoverySuite(Set(suiteClassName))

      When("the command-line runner discovers and runs the runpath's suites without the runner argument, and again with it")
      val reportedWithoutTheArgument = ReportedEvents.of(discovery.reportedWithoutTheArgument())
      val lines = discovery.eventLogWithTheArgument()

      Then(ReportersAreTold.inOrderWithoutTheArgument(reported))
      reportedWithoutTheArgument shouldBe reported

      andTheEventLog(lines)
    }
  }
}
