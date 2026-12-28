package org.scalatest.mill

import org.scalatest.consolidation.Worker
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerLauncher
import scala.concurrent.Future
import scala.concurrent.Promise

/**
 * A test worker without a process, which a test steps from one event to the next. Each step returns once everything that
 * follows from it is over, such as the recording of the event.
 *
 * @param testClassNamed give a test class by its name
 * @param haltsOnFailure whether the worker was given the argument that makes it halt on failure
 */
private[mill] final class InMemoryTestWorker(
    val worker: Worker,
    val directory: os.Path,
    source: TestClassSource,
    testClassNamed: TestClassName => InMemoryTestClass,
    haltsOnFailure: Boolean,
    threads: SteppedThreads,
    onExit: () => Unit
) extends WorkerLauncher {

  import InMemoryTestWorker.RunningTestClass

  val eventLog: SteppedEventLog = new SteppedEventLog(threads)

  private val exit: Promise[WorkerExit] = Promise()

  private var requestStart: Option[() => Boolean] = None

  private var isStarted: Boolean = false

  private var takenNext: Option[TestClassName] = None

  private var running: Option[RunningTestClass] = None

  private var started: Vector[TestClassName] = Vector.empty

  private var hasHalted: Boolean = false

  private var hasStoppedRecording: Boolean = false

  private var time: Long = 0

  /** Launch the worker. It starts only once the test starts it, as a worker does once Mill gives it a job. */
  def launch(eventLogFile: os.Path, output: RunnerOutputCapture, requestStart: () => Boolean): Future[WorkerExit] = {
    threads.locked { this.requestStart = Some(requestStart) }
    exit.future
  }

  def testClassesTaken: Set[TestClassName] = source.taken

  def testClassesStarted: Seq[TestClassName] = started

  def testClassRunning: Option[TestClassName] = running.map(_.name)

  /** Whether the worker has started, even if it has since exited. */
  def hasStarted: Boolean = isStarted

  def hasExited: Boolean = exit.isCompleted

  /**
   * Start the worker. Give whether it started. Where it did not, it has exited.
   *
   * @param beforeFirstTake called once the worker may start, and before it takes its first test class
   */
  def start(beforeFirstTake: () => Unit = () => ()): Boolean = {
    val mayStart = threads.locked(requestStart).getOrElse(throw new IllegalStateException(s"$directory has no launched worker"))
    require(!hasStarted && !hasExited, s"the worker of $directory has already been started")
    isStarted = mayStart() && {
      beforeFirstTake()
      source.takeFirst()
    }
    if (hasStarted) write(EventLogs.runStarted, EventLogs.runStarting(testCount = 0)(nextTime()))
    else exitNow()
    hasStarted
  }

  /** Take the next test class, but do not start it or pass it over yet. Give whether there was one. */
  def takeNextTestClass(): Boolean = {
    require(hasStarted && !hasExited && running.isEmpty, s"the worker of $directory has not started, has exited, or is still running a test class")
    require(takenNext.isEmpty, s"the worker of $directory has already taken its next test class")
    takenNext = source.takeNext()
    takenNext.nonEmpty
  }

  /**
   * Take the next test class, unless it is already taken, and start it. A worker that has halted passes the class over
   * instead, and reports it as not run. A worker that halts on failure and has stopped recording passes it over without a
   * report. Give whether there was a class.
   */
  def startNextTestClass(): Boolean = {
    val isTaken = takenNext.nonEmpty || takeNextTestClass()
    val passesOver = hasHalted || (haltsOnFailure && hasStoppedRecording)
    takenNext.foreach(name => if (passesOver) write(EventLogs.testClassNotRun(name.value)) else startTestClass(testClassNamed(name)))
    takenNext = None
    isTaken
  }

  /** End the worker's event log before its run, as where an event cannot be written. The running test class runs on. */
  def stopRecording(): Unit = hasStoppedRecording = true

  /** Start the next test of the running test class. Give its name. */
  def startNextTest(): TestName = {
    require(!hasHalted, s"the worker of $directory has halted")
    val testClass = runningTestClass
    val test = testClass.waiting.headOption.getOrElse(throw new IllegalStateException(s"no test is waiting in $directory"))
    running = Some(testClass.copy(waiting = testClass.waiting.tail, started = testClass.started :+ test))
    write(testClass.eventLog.testStarting(test.value)(nextTime()))
    test
  }

  /** End a started test of the running test class as succeeded. */
  def succeed(test: TestName): Unit = endTest(test)(_.testSucceeded(test.value))

  /** End a started test of the running test class as failed. */
  def fail(test: TestName): Unit = {
    endTest(test)(_.testFailed(test.value, s"${ test.value } failed"))
    haltOnFailure()
  }

  /** End a started test of the running test class as pending. */
  def pend(test: TestName): Unit = endTest(test)(_.testPending(test.value))

  /** Abort the running test class, none of whose tests is running. */
  def abortTestClass(): Unit = {
    val testClass = runningTestClassWithoutRunningTest
    write(testClass.eventLog.suiteAborted(s"${ testClass.name.value } aborted")(nextTime()))
    running = None
    haltOnFailure()
  }

  /** Complete the running test class, none of whose tests is running, without starting what it has left to run. */
  def completeTestClass(): Unit = {
    val log = runningTestClassWithoutRunningTest.eventLog
    if (hasHalted) write(log.suiteStopping(nextTime()))
    write(log.suiteCompleted(nextTime()))
    running = None
  }

  /**
   * Let the tests that are running succeed. Unless the worker has halted, then run what the test class has left, which
   * succeeds too. Then complete the class.
   */
  def finishTestClass(): Unit = {
    runningTestClass.started.foreach(succeed)
    if (!hasHalted) {
      while (runningTestClass.waiting.nonEmpty) succeed(startNextTest())
      runScopesAndNestedSuites(runningTestClass)
    }
    completeTestClass()
  }

  /**
   * Start the worker if it has not started, and finish its running test class. Then take each test class that is left, as
   * `startNextTestClass` does, and finish each one that starts. Then let the worker exit.
   */
  def runToEnd(): Unit =
    if (hasStarted || start()) {
      if (running.nonEmpty) finishTestClass()
      while (startNextTestClass()) if (running.nonEmpty) finishTestClass()
      if (hasHalted) write(EventLogs.runStopped(nextTime()), EventLogs.runEndedStopped)
      else write(EventLogs.runCompleted(nextTime()), EventLogs.runEndedCompleted)
      exitNow()
    }

  /** Let the worker exit without another step, whatever it has left to run. */
  def exitNow(): Unit = exitAs(if (hasStarted) WorkerExit.WithResult else WorkerExit.NotStarted)

  /** Let the worker die. It must have started. */
  def die(): Unit = {
    require(hasStarted, s"the worker of $directory has not started")
    exitAs(WorkerExit.WithoutResult)
  }

  private def exitAs(ended: WorkerExit): Unit = {
    exit.success(ended)
    onExit()
    threads.awaitRest()
  }

  private def startTestClass(testClass: InMemoryTestClass): Unit = {
    val log = new SuiteEventLog(testClass.wrapper.getOrElse(testClass.name).value, testClass.tests.map(_.value), testClass.scopes, testClass.nestedSuites)
    running = Some(RunningTestClass(testClass, log, waiting = testClass.tests, started = Nil))
    started :+= testClass.name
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

  private def haltOnFailure(): Unit =
    if (haltsOnFailure && !hasHalted && !hasStoppedRecording) {
      hasHalted = true
      write(EventLogs.haltedOnFailure)
    }

  private def runningTestClassWithoutRunningTest: RunningTestClass = {
    require(runningTestClass.started.isEmpty, s"a test is running in $directory")
    runningTestClass
  }

  private def runningTestClass: RunningTestClass =
    running.getOrElse(throw new IllegalStateException(s"no test class is running in $directory"))

  private def endTest(test: TestName)(event: SuiteEventLog => Long => String): Unit = {
    val testClass = runningTestClass
    require(testClass.started.contains(test), s"the test ${ test.value } is not running in $directory")
    running = Some(testClass.copy(started = testClass.started.filterNot(_ == test)))
    write(event(testClass.eventLog)(nextTime()))
  }

  private def write(lines: String*): Unit = if (!hasStoppedRecording) eventLog.write(lines*)

  private def nextTime(): Long = {
    time += 1
    time
  }
}

private[mill] object InMemoryTestWorker {

  /**
   * @param waiting the tests outside the scopes that have not started
   * @param started the tests that have started and not ended
   */
  private final case class RunningTestClass(definition: InMemoryTestClass, eventLog: SuiteEventLog, waiting: Seq[TestName], started: Seq[TestName]) {

    def name: TestClassName = definition.name
  }
}
