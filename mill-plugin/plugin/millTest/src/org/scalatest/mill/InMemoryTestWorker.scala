package org.scalatest.mill

import org.scalatest.consolidation.Worker
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.mill.arguments.HaltOnFailure
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerLauncher
import scala.concurrent.Future
import scala.concurrent.Promise

/**
 * A test worker without a process, which the test controls one step at a time. Each step returns after all its effects have
 * finished, such as the recording of an event.
 *
 * @param testClassNamed returns the test class that has the given name
 * @param haltOnFailure  if true, the worker received the argument that makes it halt on failure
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

  import InMemoryTestWorker.RunningTestClass

  val eventLog: InMemoryWorkerEventLog = new InMemoryWorkerEventLog(threads)

  private val exit: Promise[WorkerExit] = Promise()

  private var requestStart: Option[() => Boolean] = None

  private var isStarted: Boolean = false

  private var nextTestClass: Option[TestClassName] = None

  private var currentTestClass: Option[RunningTestClass] = None

  private var startedTestClasses: Vector[TestClassName] = Vector.empty

  private var hasHalted: Boolean = false

  private var hasStoppedRecording: Boolean = false

  private var time: Long = 0

  /** Launches the worker. It does not start until the test calls `start`, like a worker that waits for Mill to run its job. */
  def launch(eventLogFile: os.Path, output: RunnerOutputCapture, requestStart: () => Boolean): Future[WorkerExit] = {
    threads.locked { this.requestStart = Some(requestStart) }
    exit.future
  }

  def testClassesTaken: Set[TestClassName] = source.taken

  def testClassesStarted: Seq[TestClassName] = startedTestClasses

  def testClassRunning: Option[TestClassName] = currentTestClass.map(_.name)

  /** True if the worker has started, even if it has since exited. */
  def hasStarted: Boolean = isStarted

  def hasExited: Boolean = exit.isCompleted

  /**
   * Starts the worker. Returns true if it started. If it did not start, it has exited.
   *
   * @param beforeFirstTestClass called after the worker is allowed to start, and before it takes its first test class
   */
  def start(beforeFirstTestClass: () => Unit = () => ()): Boolean = {
    val canStart = threads.locked(requestStart).getOrElse(throw new IllegalStateException(s"$directory has no launched worker"))
    require(!hasStarted && !hasExited, s"the worker of $directory has already been started")
    isStarted = canStart() && {
      beforeFirstTestClass()
      source.takeBeforeStart()
    }
    if (hasStarted) write(EventLogs.runStarted, EventLogs.runStarting(testCount = 0)(nextTime()))
    else exitNow()
    hasStarted
  }

  /** Takes the next test class, but does not start it or record it as not run yet. Returns true if there was one. */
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
   * Takes the next test class, if the worker has not already taken it, and starts it. Returns true if there was one.
   *
   *  - If the worker has halted, it does not start the class. It records the class as not run.
   *  - If the worker halts on failure and has stopped recording, it does not start or record the class.
   */
  def startNextTestClass(): Boolean = {
    val hasNext = nextTestClass.nonEmpty || takeNextTestClass()
    val canStart = !hasHalted && !(haltOnFailure && hasStoppedRecording)
    nextTestClass.foreach(name => if (canStart) startTestClass(testClassNamed(name)) else write(EventLogs.testClassNotRun(name.value)))
    nextTestClass = None
    hasNext
  }

  /** Ends the worker's event log before its run ends, as when an event cannot be written. The running test class continues. */
  def stopRecording(): Unit = hasStoppedRecording = true

  /** Starts the next test of the running test class. Returns the test's name. */
  def startNextTest(): TestName = {
    require(!hasHalted, s"the worker of $directory has halted")
    val testClass = runningTestClass
    val test = testClass.waitingTests.headOption.getOrElse(throw new IllegalStateException(s"no test is waiting in $directory"))
    currentTestClass = Some(testClass.copy(waitingTests = testClass.waitingTests.tail, runningTests = testClass.runningTests :+ test))
    write(testClass.eventLog.testStarting(test.value)(nextTime()))
    test
  }

  def succeed(test: TestName): Unit = endTest(test)(_.testSucceeded(test.value))

  def fail(test: TestName): Unit = {
    endTest(test)(_.testFailed(test.value, s"${ test.value } failed"))
    haltAfterFailure()
  }

  def pend(test: TestName): Unit = endTest(test)(_.testPending(test.value))

  /** Aborts the running test class. None of its tests can be running. */
  def abortTestClass(): Unit = {
    val testClass = testClassWithNoRunningTest
    write(testClass.eventLog.suiteAborted(s"${ testClass.name.value } aborted")(nextTime()))
    currentTestClass = None
    haltAfterFailure()
  }

  /** Completes the running test class without running the rest of it. None of its tests can be running. */
  def completeTestClass(): Unit = {
    val log = testClassWithNoRunningTest.eventLog
    if (hasHalted) write(log.suiteStopping(nextTime()))
    write(log.suiteCompleted(nextTime()))
    currentTestClass = None
  }

  /**
   * Finishes the running test class. The tests that are running succeed. If the worker has not halted, the rest of the test
   * class then runs, and also succeeds.
   */
  def finishTestClass(): Unit = {
    runningTestClass.runningTests.foreach(succeed)
    if (!hasHalted) {
      while (runningTestClass.waitingTests.nonEmpty) succeed(startNextTest())
      runScopesAndNestedSuites(runningTestClass)
    }
    completeTestClass()
  }

  /**
   * Starts the worker if it has not started, and finishes its running test class. The worker then takes each remaining test
   * class, as in `startNextTestClass`, finishes each one that starts, and exits.
   */
  def runToEnd(): Unit =
    if (hasStarted || start()) {
      if (currentTestClass.nonEmpty) finishTestClass()
      while (startNextTestClass()) if (currentTestClass.nonEmpty) finishTestClass()
      if (hasHalted) write(EventLogs.runStopped(nextTime()), EventLogs.runEndedStopped)
      else write(EventLogs.runCompleted(nextTime()), EventLogs.runEndedCompleted)
      exitNow()
    }

  /** Makes the worker exit normally, even if it has not finished. */
  def exitNow(): Unit = exitWith(if (hasStarted) WorkerExit.WithResult else WorkerExit.NotStarted)

  /** Makes the worker die. It must have started. */
  def die(): Unit = {
    require(hasStarted, s"the worker of $directory has not started")
    exitWith(WorkerExit.WithoutResult)
  }

  private def exitWith(workerExit: WorkerExit): Unit = {
    exit.success(workerExit)
    onExit()
    threads.awaitIdle()
  }

  private def startTestClass(testClass: InMemoryTestClass): Unit = {
    val log = new SuiteEventLog(testClass.wrapper.getOrElse(testClass.name).value, testClass.tests.map(_.value), testClass.scopes, testClass.nestedSuites)
    currentTestClass = Some(RunningTestClass(testClass, log, waitingTests = testClass.tests, runningTests = Nil))
    startedTestClasses :+= testClass.name
    write(log.structure, log.suiteStarting(nextTime()))
  }

  private def runScopesAndNestedSuites(testClass: RunningTestClass): Unit = {
    val log = testClass.eventLog
    testClass.definition.scopes.foreach { scope =>
      write(log.scopeOpened(scope)(nextTime()))
      scope.tests.foreach(test => write(log.testStarting(test, Some(scope))(nextTime()), log.testSucceeded(test, Some(scope))(nextTime())))
      write(log.scopeClosed(scope)(nextTime()))
    }
    log.nestedSuites.zip(testClass.definition.nestedSuites).foreach { (nestedLog, nestedSuite) =>
      write(nestedLog.suiteStarting(nextTime()))
      nestedSuite.tests.foreach(test => write(nestedLog.testStarting(test)(nextTime()), nestedLog.testSucceeded(test)(nextTime())))
      write(nestedLog.suiteCompleted(nextTime()))
    }
  }

  private def haltAfterFailure(): Unit =
    if (haltOnFailure && !hasHalted && !hasStoppedRecording) {
      hasHalted = true
      write(EventLogs.haltedOnFailure)
    }

  private def testClassWithNoRunningTest: RunningTestClass = {
    require(runningTestClass.runningTests.isEmpty, s"a test is running in $directory")
    runningTestClass
  }

  private def runningTestClass: RunningTestClass =
    currentTestClass.getOrElse(throw new IllegalStateException(s"no test class is running in $directory"))

  private def endTest(test: TestName)(event: SuiteEventLog => Long => String): Unit = {
    val testClass = runningTestClass
    require(testClass.runningTests.contains(test), s"the test ${ test.value } is not running in $directory")
    currentTestClass = Some(testClass.copy(runningTests = testClass.runningTests.filterNot(_ == test)))
    write(event(testClass.eventLog)(nextTime()))
  }

  private def write(lines: String*): Unit = if (!hasStoppedRecording) eventLog.write(lines*)

  private def nextTime(): Long = {
    time += 1
    time
  }
}

private[mill] object InMemoryTestWorker {

  /** @param waitingTests the tests that have not started, without those that are in a scope */
  private final case class RunningTestClass(
      definition: InMemoryTestClass,
      eventLog: SuiteEventLog,
      waitingTests: Seq[TestName],
      runningTests: Seq[TestName]
  ) {

    def name: TestClassName = definition.name
  }
}
