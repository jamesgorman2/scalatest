package org.scalatest.mill

import java.util.concurrent.ConcurrentLinkedQueue
import mill.javalib.testrunner.TestRunnerUtils
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.consolidation.WorkerResultEntry
import org.scalatest.mill.workers.WorkerProvider
import org.scalatest.tools.Framework
import sbt.testing.Event
import sbt.testing.Logger
import sbt.testing.NestedSuiteSelector
import sbt.testing.Selector
import sbt.testing.SubclassFingerprint
import sbt.testing.SuiteSelector
import sbt.testing.TaskDef
import scala.jdk.CollectionConverters.IterableHasAsScala

/**
 * What a run of ScalaTest's own `Framework` gave.
 *
 * @param eventLog the lines of its test event log
 * @param events   the events that it sent to the build tool
 */
private[mill] final case class FrameworkRun(eventLog: Seq[String], events: Seq[Event]) {

  /** The entries of the result that a test worker writes after this run, as `WorkerProvider` gives them. */
  def workerResult: Vector[WorkerResultEntry] = TestRunnerUtils.parseRunTaskResults(events.iterator).map(WorkerProvider.entryOf).toVector
}

private[mill] object FrameworkRun {

  /** Runs the test classes in this process. */
  def of(haltOnFailure: Boolean, testClasses: InMemoryTestClass*): FrameworkRun =
    TemporaryFolder.within("framework-run") { directory =>
      val eventLogFile = directory / "event-log.jsonl"
      val events = new ConcurrentLinkedQueue[Event]
      val framework = new Framework
      val arguments = RunnerArgument.forEventLogFile(eventLogFile.toNIO) ++ (if (haltOnFailure) RunnerArgument.forHaltOnFailure else Nil)
      val runner = framework.runner(arguments.toArray, Array.empty, getClass.getClassLoader)
      val fingerprint = framework.fingerprints.collectFirst { case suite: SubclassFingerprint => suite }.get
      testClasses.foreach { testClass =>
        val selectors = new SuiteSelector +: testClass.nestedSuites.map(suite => new NestedSuiteSelector(suite.className))
        // `@DoNotDiscover` stops this build from running these suites as its own tests. A test class that has it runs only
        // if it is explicitly specified, so each test class is marked as explicitly specified, unless the test needs it to
        // be passed over.
        val task = new TaskDef(testClass.name.value, fingerprint, /* explicitlySpecified = */ testClass.isDiscoverable, selectors.toArray[Selector])
        runner.tasks(Array(task)).foreach(_.execute(events.add(_), Array.empty[Logger]))
      }
      runner.done()
      FrameworkRun(os.read.lines(eventLogFile), events.asScala.toSeq)
    }
}
