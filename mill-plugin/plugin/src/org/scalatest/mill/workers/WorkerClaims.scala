package org.scalatest.mill.workers

import org.scalatest.events.TestClassName

/**
 * The files in which Mill 1.3.1 records the test classes that one worker took from its queue.
 *
 * @param workerDirectory the folder of the worker's files
 */
private[mill] final class WorkerClaims(workerDirectory: os.Path) {

  /**
   * The test classes that the worker took. Complete only once the worker has ended.
   *
   * Neither place is complete alone: `claim.log` can lack the first class of a worker that died, and on Windows the
   * `claim` folder can lack a class that two workers took at once.
   */
  def testClassesTaken: Set[TestClassName] = (namedInLog ++ namedInFolder).map(TestClassName(_)).toSet

  private def namedInLog: Seq[String] = {
    val log = workerDirectory / "claim.log"
    if (os.exists(log)) os.read.lines(log).collect { case s"CLAIM $testClass $_" => testClass } else Nil
  }

  private def namedInFolder: Seq[String] = {
    val folder = workerDirectory / "claim"
    if (os.exists(folder)) os.list(folder).map(_.last) else Nil
  }
}
