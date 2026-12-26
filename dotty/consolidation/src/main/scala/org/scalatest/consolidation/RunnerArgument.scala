package org.scalatest.consolidation

import java.nio.file.Path
import org.scalatest.arguments.TestEventLogFileArgument
import org.scalatest.arguments.WorkerHaltOnFailureArgument

/**
 * Gives the ScalaTest runner arguments with which a build tool makes a run write its test event log, and halt on
 * failure. Only this fork's runners accept them.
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
   * Returns the arguments to add to a JVM run's ScalaTest arguments so that the run starts no further test or test
   * class once one of its suites has had a failure. ScalaTest refuses them unless the run is also given those of
   * [[forEventLogFile]].
   */
  def forHaltingOnFailure: Seq[String] = WorkerHaltOnFailureArgument().args
}
