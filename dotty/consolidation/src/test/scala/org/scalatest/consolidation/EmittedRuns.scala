package org.scalatest.consolidation

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import org.scalatest.Assertions
import org.scalatest.events.TestEventLogEncoder
import org.scalatest.tools.Framework
import org.scalatest.tools.TestEventLogArgument
import org.scalatest.tools.TestEventLogEmitter
import sbt.testing.EventHandler
import sbt.testing.Logger
import sbt.testing.Selector
import sbt.testing.SubclassFingerprint
import sbt.testing.SuiteSelector
import sbt.testing.Task
import sbt.testing.TaskDef
import scala.annotation.tailrec

private[consolidation] trait EmittedRuns { this: Assertions & ConsolidatedRuns & JsonOutputs =>

  private val ignoringEvents: EventHandler = _ => ()

  // The emitter writes to memory and ignores this file, but the argument still makes `Framework` choose its reporters
  // as it does for a run that writes a test event log.
  private val eventLogArgument: List[String] = TestEventLogArgument.forFile("events.log")

  /** Runs the suite classes as a build tool runs the classes it discovers, in one run of one `Framework` runner. */
  def eventLogOfFrameworkRun(suiteClasses: Seq[Class[?]], runnerArguments: Seq[String] = Nil): Vector[RunEvent] = {
    val eventLog = new ByteArrayOutputStream
    eventLog.write(TestEventLogEncoder.runStarted(1L, "2026-01-02T03:04:05.678Z").getBytes(StandardCharsets.UTF_8))
    val framework = new Framework
    val runner =
      framework.runner((eventLogArgument ++ runnerArguments).toArray, Array.empty, getClass.getClassLoader, _ => Some(TestEventLogEmitter.appendingTo(eventLog)))
    try {
      val fingerprint = framework.fingerprints
        .collectFirst { case subclass: SubclassFingerprint => subclass }
        .getOrElse(fail("the framework has no subclass fingerprint"))
      val taskDefs = suiteClasses.map(suiteClass => new TaskDef(suiteClass.getName, fingerprint, false, Array[Selector](new SuiteSelector)))
      executeAll(runner.tasks(taskDefs.toArray).toList)
    } finally runner.done()
    new String(eventLog.toByteArray, StandardCharsets.UTF_8).split('\n').toVector.map(RunEvent.decode)
  }

  @tailrec
  private def executeAll(tasks: List[Task]): Unit =
    tasks match {
      case task :: rest => executeAll(task.execute(ignoringEvents, Array.empty[Logger]).toList ::: rest)
      case Nil => ()
    }

  def colourMarkedTreeLinesFrom(eventLog: Vector[RunEvent]): Vector[String] =
    colourMarkedOutputAfter(_.addRunOf(eventLog)).treeLines
}
