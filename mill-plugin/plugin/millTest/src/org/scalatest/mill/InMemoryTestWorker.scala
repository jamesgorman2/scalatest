package org.scalatest.mill

import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerResultEntry
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.mill.arguments.HaltOnFailure
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerLauncher
import sbt.testing.SuiteSelector
import scala.concurrent.Future
import scala.concurrent.Promise
import scala.util.Failure
import scala.util.Success
import scala.util.Try

/**
 * A test worker without a process, which the test controls one step at a time. Each step returns after all its effects have
 * finished, such as the recording of an event.
 */
private[mill] final class InMemoryTestWorker(
    val worker: Worker,
    val directory: os.Path,
    source: TestClassSource,
    testClassNamed: TestClassName => InMemoryTestClass,
    haltOnFailure: HaltOnFailure,
    threads: InMemoryBuildThreads,
    onExit: () => Unit
) extends WorkerLauncher {

  import InMemoryTestWorker.LoggedNestedSuite
  import InMemoryTestWorker.RunningTestClass

  val eventLog: InMemoryWorkerEventLog = new InMemoryWorkerEventLog(threads)

  private val exit: Promise[WorkerExit] = Promise()

  private var startRequest: Option[() => Boolean] = None

  private var output: Option[RunnerOutputCapture] = None

  private var isStarted: Boolean = false

  private var nextTestClass: Option[TestClassName] = None

  private var currentTestClass: Option[RunningTestClass] = None

  private var startedTestClasses: Vector[TestClassName] = Vector.empty

  private var isStopping: Boolean = false

  private var hasHalted: Boolean = false

  private var hasStoppedRecording: Boolean = false

  private var resultEntries: Vector[WorkerResultEntry] = Vector.empty

  private var time: Long = 0

  /** Launches the worker. It does not start until the test calls `start`, like a worker that waits for Mill to run its job. */
  def launch(eventLogFile: os.Path, output: RunnerOutputCapture, requestStart: () => Boolean): Future[WorkerExit] = {
    threads.locked {
      startRequest = Some(requestStart)
      this.output = Some(output)
    }
    exit.future
  }

  def assignedTestClasses: Set[TestClassName] = source.assigned

  def testClassesStarted: Seq[TestClassName] = startedTestClasses

  def testClassRunning: Option[TestClassName] = currentTestClass.map(_.name)

  def hasStarted: Boolean = isStarted

  def hasExited: Boolean = exit.isCompleted

  def start(beforeFirstTestClass: () => Unit = () => ()): Boolean = {
    isStarted = requestStart() && {
      beforeFirstTestClass()
      source.assignBeforeStart()
    }
    if (hasStarted) write(EventLogs.runStarted, EventLogs.runStarting(testCount = 0)(nextTime()))
    else exitNow()
    hasStarted
  }

  /** Ends the worker's process before its run starts, as when its JVM does not accept one of its options. */
  def exitBeforeRunStarts(): Unit = endBeforeRunStarts(Success(WorkerExit.WithoutResult))

  /** Fails the launch of the worker. If it takes its test classes from a queue, it has claimed the first one by then. */
  def failToLaunch(error: Throwable): Unit = endBeforeRunStarts(Failure(error))

  def takeNextTestClass(): Boolean = {
    require(
      hasStarted && !hasExited && currentTestClass.isEmpty,
      s"the worker of $directory has not started, has exited, or is still running a test class"
    )
    require(nextTestClass.isEmpty, s"the worker of $directory has already taken its next test class")
    nextTestClass = source.takeNext()
    nextTestClass.nonEmpty
  }

  /**
   * After the worker has logged that it took a test class, puts the class's file back in the queue, so that another worker
   * can take the class too. On Windows, two workers can both succeed in moving the file of the same class. The file is then
   * in the folder of only one of them.
   */
  def returnToQueue(testClass: TestClassName): Unit =
    os.move(directory / "claim" / testClass.value, directory / os.up / "test-classes" / testClass.value)

  /**
   * The worker cannot take another test class from the queue after this, because it cannot move the class's file. Like
   * Mill's worker, it ignores the error and ends normally.
   */
  def failToTakeLaterTestClasses(): Unit = os.remove.all(directory / "claim")

  /** The worker cannot take another test class after this, because it cannot log it. */
  def makeClaimFilesUnreadable(): Unit = {
    val claimLog = directory / "claim.log"
    os.remove(claimLog)
    os.makeDir(claimLog)
  }

  /**
   * Returns true if there was a next test class, even if it is not discoverable. The worker does not start such a class or
   * write an event for it.
   */
  def startNextTestClass(): Boolean = {
    val testClass = removeNextTestClass()
    testClass.map(testClassNamed).filter(_.isDiscoverable).foreach { discoverable =>
      if (canStartTestClass) startTestClass(discoverable)
      else if (hasHalted) write(EventLogs.testClassNotRun(discoverable.name.value))
    }
    testClass.nonEmpty
  }

  /**
   * Reports that the run starts on the next test class without then reporting its suite, as when the process ends while it
   * builds the suite.
   */
  def reportStartOnNextTestClass(): Unit = {
    require(canStartTestClass, s"the worker of $directory cannot start another test class")
    reportStartOn(removeNextTestClass().getOrElse(throw new IllegalStateException(s"no test class is left in $directory")))
  }

  /** Ends the worker's event log before its run ends, as when an event cannot be written. The running test class continues. */
  def stopRecording(): Unit = hasStoppedRecording = true

  /** Stops the run without halting it, as when a test calls `requestStop` on the run's `Stopper`. */
  def requestStop(): Unit = {
    require(currentTestClass.nonEmpty, s"no test class is running in $directory")
    isStopping = true
  }

  def printLine(line: String): Unit = {
    require(hasStarted && !hasExited, s"the worker of $directory has not started, or has exited")
    threads.locked(output).foreach(_.stdout.print(s"$line\n"))
  }

  def startNextTest(): TestName = {
    require(!runningTestClass.nextTestIsIgnored, s"the next test in $directory is marked as ignored")
    val test = takeNextTest()
    val testClass = runningTestClass
    currentTestClass = Some(testClass.copy(runningTests = testClass.runningTests :+ test))
    write(testClass.eventLog.testStarting(test.value)(nextTime()))
    test
  }

  /** Reports the next test as ignored, without starting it. */
  def ignoreNextTest(): Unit = {
    require(runningTestClass.nextTestIsIgnored, s"the next test in $directory is not marked as ignored")
    val test = takeNextTest()
    reportOutcome(test)(_.testIgnored(test.value))
  }

  def succeed(test: TestName): Unit = endTest(test)(_.testSucceeded(test.value))

  def fail(test: TestName): Unit = {
    endTest(test)(_.testFailed(test.value, s"${ test.value } failed"))
    haltAfterFailure()
  }

  def cancel(test: TestName): Unit = {
    endTest(test)(_.testCanceled(test.value, s"${ test.value } canceled"))
    haltAfterFailure()
  }

  def pend(test: TestName): Unit = endTest(test)(_.testPending(test.value))

  /**
   * Runs everything in the running test class that comes before its next nested suite, and then starts that suite. None of
   * the suite's tests starts.
   */
  def startNextNestedSuite(): Unit = {
    require(!isStopping, s"the run of $directory is stopping")
    requireNothingRunningInTestClass()
    runTestsAndScopes()
    val testClass = runningTestClass
    val nestedSuite = testClass.waitingNestedSuites.headOption.getOrElse(throw new IllegalStateException(s"no nested suite is waiting in $directory"))
    currentTestClass = Some(testClass.copy(waitingNestedSuites = testClass.waitingNestedSuites.tail, runningNestedSuite = Some(nestedSuite)))
    write(nestedSuite.eventLog.suiteStarting(nextTime()))
  }

  def abortTestClass(): Unit = {
    requireNothingRunningInTestClass()
    val testClass = runningTestClass
    write(testClass.eventLog.suiteAborted(s"${ testClass.name.value } aborted")(nextTime()))
    addToResult(testClass.name, (new SuiteSelector).toString)
    currentTestClass = None
    haltAfterFailure()
  }

  /** Completes the running test class without running the rest of it. */
  def completeTestClass(): Unit = {
    requireNothingRunningInTestClass()
    completeSuite(runningTestClass.eventLog)
    currentTestClass = None
  }

  def finishTestClass(): Unit = {
    runningTestClass.runningTests.foreach(succeed)
    if (!isStopping) runTestsAndScopes()
    finishRunningNestedSuite()
    while (!isStopping && runningTestClass.waitingNestedSuites.nonEmpty) {
      startNextNestedSuite()
      finishRunningNestedSuite()
    }
    completeTestClass()
  }

  def runToEnd(): Unit =
    if (hasStarted || start()) {
      if (currentTestClass.nonEmpty) finishTestClass()
      while (startNextTestClass()) if (currentTestClass.nonEmpty) finishTestClass()
      if (isStopping) write(EventLogs.runStopped(nextTime()), EventLogs.runEndedStopped)
      else write(EventLogs.runCompleted(nextTime()), EventLogs.runEndedCompleted)
      exitNow()
    }

  def exitNow(): Unit = exitWith(Success(if (hasStarted) WorkerExit.WithResult(resultEntries) else WorkerExit.NotStarted))

  def die(): Unit = {
    require(hasStarted, s"the worker of $directory has not started")
    exitWith(Success(WorkerExit.WithoutResult))
  }

  /** Returns true if the worker is allowed to start. */
  private def requestStart(): Boolean = {
    val request = threads.locked(startRequest).getOrElse(throw new IllegalStateException(s"$directory has no launched worker"))
    require(!hasStarted && !hasExited, s"the worker of $directory has already been started")
    request()
  }

  private def endBeforeRunStarts(end: Try[WorkerExit]): Unit = {
    val isAssigned = requestStart() && source.assignBeforeStart()
    require(isAssigned, s"the worker of $directory cannot start")
    exitWith(end)
  }

  private def exitWith(end: Try[WorkerExit]): Unit = {
    exit.complete(end)
    onExit()
    threads.awaitIdle()
  }

  private def canStartTestClass: Boolean = !isStopping && !(haltOnFailure && hasStoppedRecording)

  private def removeNextTestClass(): Option[TestClassName] = {
    if (nextTestClass.isEmpty) takeNextTestClass()
    val testClass = nextTestClass
    nextTestClass = None
    testClass
  }

  private def reportStartOn(testClass: TestClassName): Unit = {
    startedTestClasses :+= testClass
    write(EventLogs.testClassStarting(testClass))
  }

  private def startTestClass(testClass: InMemoryTestClass): Unit = {
    val log = new SuiteEventLog(
      testClass.wrapper.getOrElse(testClass.name).value,
      testClass.tests.map(_.value),
      testClass.scopes,
      testClass.nestedSuites,
      testClass = testClass.wrapper.map(_ => testClass.name),
      ignoredTests = testClass.ignoredTests.map(_.value)
    )
    currentTestClass = Some(
      RunningTestClass(
        testClass,
        log,
        waitingTests = testClass.tests,
        runningTests = Nil,
        waitingScopes = testClass.scopes,
        waitingNestedSuites = log.nestedSuites.zip(testClass.nestedSuites).map(LoggedNestedSuite(_, _)),
        runningNestedSuite = None
      )
    )
    reportStartOn(testClass.name)
    write(log.structure, log.suiteStarting(nextTime()))
  }

  private def takeNextTest(): TestName = {
    require(!isStopping, s"the run of $directory is stopping")
    val testClass = runningTestClass
    val test = testClass.waitingTests.headOption.getOrElse(throw new IllegalStateException(s"no test is waiting in $directory"))
    currentTestClass = Some(testClass.copy(waitingTests = testClass.waitingTests.tail))
    test
  }

  private def runTestsAndScopes(): Unit = {
    while (runningTestClass.waitingTests.nonEmpty) {
      if (runningTestClass.nextTestIsIgnored) ignoreNextTest() else succeed(startNextTest())
    }
    val testClass = runningTestClass
    val log = testClass.eventLog
    testClass.waitingScopes.foreach { scope =>
      write(log.scopeOpened(scope)(nextTime()))
      scope.tests.foreach { test =>
        write(log.testStarting(test, Some(scope))(nextTime()), log.testSucceeded(test, Some(scope))(nextTime()))
        addToResult(testClass.name, s"${ scope.name } $test")
      }
      write(log.scopeClosed(scope)(nextTime()))
    }
    currentTestClass = Some(testClass.copy(waitingScopes = Nil))
  }

  private def finishRunningNestedSuite(): Unit = {
    val testClass = runningTestClass
    testClass.runningNestedSuite.foreach { nestedSuite =>
      val log = nestedSuite.eventLog
      if (!isStopping) {
        nestedSuite.definition.tests.foreach { test =>
          write(log.testStarting(test)(nextTime()), log.testSucceeded(test)(nextTime()))
          addToResult(testClass.name, s"${ nestedSuite.definition.className }.$test")
        }
      }
      completeSuite(log)
    }
    currentTestClass = Some(testClass.copy(runningNestedSuite = None))
  }

  private def completeSuite(log: SuiteEventLog): Unit = {
    if (isStopping) write(log.suiteStopping(nextTime()))
    write(log.suiteCompleted(nextTime()))
  }

  private def haltAfterFailure(): Unit =
    if (haltOnFailure && !isStopping && !hasStoppedRecording) {
      isStopping = true
      hasHalted = true
      write(EventLogs.haltedOnFailure)
    }

  private def requireNothingRunningInTestClass(): Unit = {
    require(runningTestClass.runningTests.isEmpty, s"a test is running in $directory")
    require(runningTestClass.runningNestedSuite.isEmpty, s"a nested suite is running in $directory")
  }

  private def runningTestClass: RunningTestClass =
    currentTestClass.getOrElse(throw new IllegalStateException(s"no test class is running in $directory"))

  private def endTest(test: TestName)(event: SuiteEventLog => Long => String): Unit = {
    val testClass = runningTestClass
    require(testClass.runningTests.contains(test), s"the test ${ test.value } is not running in $directory")
    currentTestClass = Some(testClass.copy(runningTests = testClass.runningTests.filterNot(_ == test)))
    reportOutcome(test)(event)
  }

  private def reportOutcome(test: TestName)(event: SuiteEventLog => Long => String): Unit = {
    val testClass = runningTestClass
    write(event(testClass.eventLog)(nextTime()))
    addToResult(testClass.name, test.value)
  }

  /** @param text the text that Mill gives a test that reported an outcome, or a suite that aborted */
  private def addToResult(testClass: TestClassName, text: String): Unit = resultEntries :+= WorkerResultEntry(testClass, text)

  private def write(lines: String*): Unit = if (!hasStoppedRecording) eventLog.write(lines*)

  private def nextTime(): Long = {
    time += 1
    time
  }
}

private[mill] object InMemoryTestWorker {

  private final case class RunningTestClass(
      definition: InMemoryTestClass,
      eventLog: SuiteEventLog,
      waitingTests: Seq[TestName],
      runningTests: Seq[TestName],
      waitingScopes: Seq[TestScope],
      waitingNestedSuites: Seq[LoggedNestedSuite],
      runningNestedSuite: Option[LoggedNestedSuite]
  ) {

    def name: TestClassName = definition.name

    def nextTestIsIgnored: Boolean = waitingTests.headOption.exists(definition.ignoredTests)
  }

  private final case class LoggedNestedSuite(eventLog: SuiteEventLog, definition: NestedSuite)
}
