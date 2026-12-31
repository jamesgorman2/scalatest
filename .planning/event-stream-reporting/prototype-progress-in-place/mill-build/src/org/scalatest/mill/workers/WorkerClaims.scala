package org.scalatest.mill.workers

import org.scalatest.events.TestClassName

/** The files in which Mill 1.3.1 records the test classes that one worker took from its queue. */
private[mill] final class WorkerClaims(workerDirectory: os.Path) {

  /**
   * The test classes that the worker is known to have taken. The set is complete only after the worker has ended.
   *
   * It combines `claim.log` and the `claim` folder, because a class that the worker took can be missing from either:
   *
   *  - `claim.log` does not contain the class if the worker died before it logged the class.
   *  - On Windows, the `claim` folder might not contain the class if, at the same moment, another worker took the class or
   *    [[TestQueueDrain]] deleted its file.
   *
   * If both happen to the same class, this set does not contain it.
   */
  def testClassesTaken: Set[TestClassName] = (classNamesInLog ++ classNamesInFolder).map(TestClassName(_)).toSet

  private def classNamesInLog: Seq[String] = {
    val log = workerDirectory / "claim.log"
    if (os.exists(log)) os.read.lines(log).collect { case s"CLAIM $testClass $_" => testClass } else Nil
  }

  private def classNamesInFolder: Seq[String] = {
    val folder = workerDirectory / "claim"
    if (os.exists(folder)) os.list(folder).map(_.last) else Nil
  }
}
