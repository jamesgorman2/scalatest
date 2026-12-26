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
 * @param testsOf give the names of a test class's tests, in order
 */
private[mill] final class InMemoryTestWorker(
    val worker: Worker,
    val directory: os.Path,
    source: TestClassSource,
    testsOf: TestClassName => Seq[TestName],
    threads: SteppedThreads,
    onExit: () => Unit
) extends WorkerLauncher {

  import InMemoryTestWorker.RunningTestClass

  val eventLog: SteppedEventLog = new SteppedEventLog(threads)

  private val exit: Promise[WorkerExit] = Promise()

  private var tryStart: Option[() => Boolean] = None

  private var isStarted: Boolean = false

  private var running: Option[RunningTestClass] = None

  private var started: Vector[TestClassName] = Vector.empty

  private var time: Long = 0

  /** Launch the worker. It starts only once the test starts it, as a worker does once Mill gives it a job. */
  def launch(eventLogFile: os.Path, output: RunnerOutputCapture, tryStart: () => Boolean): Future[WorkerExit] = {
    threads.locked { this.tryStart = Some(tryStart) }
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
    val mayStart = threads.locked(tryStart).getOrElse(throw new IllegalStateException(s"$directory has no launched worker"))
    require(!hasStarted && !hasExited, s"the worker of $directory has already been started")
    isStarted = mayStart() && {
      beforeFirstTake()
      source.takeFirst()
    }
    if (hasStarted) write(EventLogs.runStarted, EventLogs.runStarting(testCount = 0)(nextTime()))
    else exitNow()
    hasStarted
  }

  /** Take the next test class and start it. Give whether there was one. */
  def startNextTestClass(): Boolean = {
    require(hasStarted && !hasExited && running.isEmpty, s"the worker of $directory has not started, has exited, or is still running a test class")
    val taken = source.takeNext()
    taken.foreach { name =>
      val tests = testsOf(name)
      val log = new SuiteEventLog(name.value, tests.map(_.value))
      running = Some(RunningTestClass(name, log, waiting = tests, started = Nil))
      started :+= name
      write(log.structure, log.suiteStarting(nextTime()))
    }
    taken.nonEmpty
  }

  /** Start the next test of the running test class. Give its name. */
  def startNextTest(): TestName = {
    val testClass = runningTestClass
    val test = testClass.waiting.headOption.getOrElse(throw new IllegalStateException(s"no test is waiting in $directory"))
    running = Some(testClass.copy(waiting = testClass.waiting.tail, started = testClass.started :+ test))
    write(testClass.eventLog.testStarting(test.value)(nextTime()))
    test
  }

  /** End a started test of the running test class as succeeded. */
  def succeed(test: TestName): Unit = endTest(test)(_.testSucceeded(test.value))

  /** End a started test of the running test class as failed. */
  def fail(test: TestName): Unit = endTest(test)(_.testFailed(test.value, s"${ test.value } failed"))

  /** End a started test of the running test class as pending. */
  def pend(test: TestName): Unit = endTest(test)(_.testPending(test.value))

  /** Let each test of the running test class that has not ended succeed, then complete the class. */
  def finishTestClass(): Unit = {
    runningTestClass.started.foreach(succeed)
    while (runningTestClass.waiting.nonEmpty) succeed(startNextTest())
    write(runningTestClass.eventLog.suiteCompleted(nextTime()))
    running = None
  }

  /** Start the worker if it has not started, let every test class that it still gets finish, then let it exit. */
  def runToEnd(): Unit =
    if (hasStarted || start()) {
      if (running.nonEmpty) finishTestClass()
      while (startNextTestClass()) finishTestClass()
      write(EventLogs.runCompleted(nextTime()), EventLogs.runEndedCompleted)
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

  private def runningTestClass: RunningTestClass =
    running.getOrElse(throw new IllegalStateException(s"no test class is running in $directory"))

  private def endTest(test: TestName)(event: SuiteEventLog => Long => String): Unit = {
    val testClass = runningTestClass
    require(testClass.started.contains(test), s"the test ${ test.value } is not running in $directory")
    running = Some(testClass.copy(started = testClass.started.filterNot(_ == test)))
    write(event(testClass.eventLog)(nextTime()))
  }

  private def write(lines: String*): Unit = eventLog.write(lines*)

  private def nextTime(): Long = {
    time += 1
    time
  }
}

private[mill] object InMemoryTestWorker {

  /**
   * @param waiting the tests that have not started
   * @param started the tests that have started and not ended
   */
  private final case class RunningTestClass(name: TestClassName, eventLog: SuiteEventLog, waiting: Seq[TestName], started: Seq[TestName])
}
