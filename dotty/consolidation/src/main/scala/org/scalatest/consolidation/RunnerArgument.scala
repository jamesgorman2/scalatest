package org.scalatest.consolidation

import java.nio.file.Path
import org.scalatest.arguments.TestEventLogFileArgument
import org.scalatest.arguments.WorkerHaltOnFailureArgument

/**
 * The ScalaTest runner arguments that make a run write its test event log or halt on failure. Only this fork accepts
 * them, and only on the JVM.
 */
object RunnerArgument {

  /**
   * Returns the arguments to add to a run's ScalaTest arguments so that the run writes its test event log to the
   * given file.
   *
   * @param eventLogFile the absolute path of the file, in a folder that exists
   * @throws java.lang.IllegalArgumentException if the path is not absolute
   */
  def forEventLogFile(eventLogFile: Path): Seq[String] = {
    require(eventLogFile.isAbsolute, s"the event log file's path must be absolute, but was $eventLogFile")
    TestEventLogFileArgument(eventLogFile.toString).args
  }

  /**
   * Returns the arguments to add to a run's ScalaTest arguments so that the run starts no further test or test class
   * once one of its suites has had a failure. Only a run started through ScalaTest's `sbt.testing.Framework` on the JVM
   * accepts them, and only together with those of [[forEventLogFile]]. `Runner`, Scala.js and Scala Native refuse them.
   */
  def forHaltingOnFailure: Seq[String] = WorkerHaltOnFailureArgument().args
}
