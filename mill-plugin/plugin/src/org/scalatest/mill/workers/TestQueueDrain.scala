package org.scalatest.mill.workers

import java.nio.file.NoSuchFileException
import scala.annotation.tailrec
import scala.util.{Failure, Success, Try}

/**
 * Empty the queues of a module's fork groups, so that the module's workers find no further test class. A queue is a folder
 * that holds one file, called here a class file, for each test class that no worker has taken.
 *
 * @param deleteFile delete a file, throwing a `NoSuchFileException` where it is already gone
 * @param pause      wait before trying again to delete the files that could not be deleted
 */
private[mill] final class TestQueueDrain(
  deleteFile: os.Path => Unit = os.remove(_, checkExists = true),
  pause:      () => Unit = () => Thread.sleep(TestQueueDrain.pauseMillis),
) {

  import TestQueueDrain.*

  /**
   * Drain a module's queues, trying each class file once.
   *
   * @param moduleDirectory the module directory
   * @return whether every class file is gone
   */
  def drain(moduleDirectory: os.Path): Boolean =
    // The caller can be on a thread of another module's task, which Mill's filesystem checker does not let write here.
    os.checker.withValue(os.Checker.Nop) {
      succeedsForEach(Try(queuesOf(moduleDirectory)))(drainQueue)
    }

  /**
   * Drain the queues of every module, trying again a few times where a class file could not be deleted. A class file that
   * still cannot be deleted is left.
   *
   * @param moduleDirectories the module directories
   */
  def drainAll(moduleDirectories: Seq[os.Path]): Unit =
    drainAgain(moduleDirectories.filterNot(drain), passesLeft = maxFurtherPasses)

  @tailrec
  private def drainAgain(undrained: Seq[os.Path], passesLeft: Int): Unit =
    if (undrained.nonEmpty && passesLeft > 0) {
      pause()
      drainAgain(undrained.filterNot(drain), passesLeft - 1)
    }

  // A worker lists its queue's folder after its first class, and dies where the folder is missing, so the folder stays.
  private def drainQueue(queue: os.Path): Boolean = succeedsForEach(Try(os.list(queue)))(delete)

  private def delete(classFile: os.Path): Boolean =
    Try(deleteFile(classFile)) match {
      case Success(_) => true
      // A worker has taken the class.
      case Failure(_: NoSuchFileException) => true
      case Failure(_) => false
    }
}

private[mill] object TestQueueDrain {

  val maxFurtherPasses: Int = 5

  private val pauseMillis: Long = 20

  // Where a module has one fork group and no parallel workers, its worker runs in this folder of the module's directory, so
  // a `test-classes` folder there is the user's.
  private val workingDirectoryName: String = "sandbox"

  private def queuesOf(moduleDirectory: os.Path): Seq[os.Path] = {
    val subfolders = if (os.isDir(moduleDirectory)) os.list(moduleDirectory).filter(_.last != workingDirectoryName) else Nil
    (moduleDirectory +: subfolders).map(_ / "test-classes").filter(os.isDir(_))
  }

  /** Call `act` for every path, even after a call fails. Give whether the paths could be listed and every call succeeded. */
  private def succeedsForEach(paths: Try[Seq[os.Path]])(act: os.Path => Boolean): Boolean =
    paths match {
      case Success(listed) => listed.map(act).forall(identity)
      case Failure(_) => false
    }
}
