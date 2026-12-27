package org.scalatest.mill.workers

import org.scalatest.events.TestClassName

/**
 * The files in which Mill 1.3.1 records the test classes that one worker took from its queue.
 *
 * @param workerDirectory the folder of the worker's files
 */
private[mill] final class WorkerClaims(workerDirectory: os.Path) {

  /**
   * The test classes that the worker's claim files name. Complete only once the worker has ended.
   *
   * Read from both `claim.log` and the `claim` folder, because each can lack a class that the worker took. `claim.log`
   * lacks a class that the worker died before logging. On Windows, the `claim` folder can lack a class that another
   * worker took, or whose file [[TestQueueDrain]] deleted, as this worker took it. Where both happen to one class,
   * neither names it.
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
