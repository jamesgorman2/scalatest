package org.scalatest.mill.workers

import java.nio.file.NoSuchFileException
import scala.annotation.tailrec
import scala.util.{Failure, Success, Try}

/**
 * Empties the queues of a module's fork groups, so that the module's workers do not find any more test classes. A queue is
 * a folder that contains one file for each test class that no worker has taken. The code here calls it a class file.
 *
 * @param deleteFile deletes a file. It throws a `NoSuchFileException` if the file does not exist.
 * @param pause      waits before the next attempt to delete the files that could not be deleted
 */
private[mill] final class TestQueueDrain(
  deleteFile: os.Path => Unit = os.remove(_, checkExists = true),
  pause:      () => Unit = () => Thread.sleep(TestQueueDrain.pauseMillis),
) {

  import TestQueueDrain.*

  /**
   * Empties the queues of a module. It tries to delete each class file only once.
   *
   * @return true if no class file is left
   */
  def drain(moduleDirectory: os.Path): Boolean =
    // The calling thread can belong to another module's task. Mill's filesystem checker does not let that task write here.
    os.checker.withValue(os.Checker.Nop) {
      applyToEach(Try(queuesIn(moduleDirectory)))(drainQueue)
    }

  /**
   * Empties the queues of every module. If a class file cannot be deleted, it tries again up to [[maxRetries]] times, and
   * then leaves the file.
   */
  def drainAll(moduleDirectories: Seq[os.Path]): Unit =
    retryDrain(moduleDirectories.filterNot(drain), retriesLeft = maxRetries)

  @tailrec
  private def retryDrain(undrained: Seq[os.Path], retriesLeft: Int): Unit =
    if (undrained.nonEmpty && retriesLeft > 0) {
      pause()
      retryDrain(undrained.filterNot(drain), retriesLeft - 1)
    }

  // Do not delete the folder. A worker lists the folder after its first test class, and dies if it does not exist.
  private def drainQueue(queue: os.Path): Boolean = applyToEach(Try(os.list(queue)))(delete)

  private def delete(classFile: os.Path): Boolean =
    Try(deleteFile(classFile)) match {
      case Success(_) => true
      // A worker has already taken the test class.
      case Failure(_: NoSuchFileException) => true
      case Failure(_) => false
    }
}

private[mill] object TestQueueDrain {

  val maxRetries: Int = 5

  private val pauseMillis: Long = 20

  // If a module has one fork group and no parallel workers, its worker runs in this subfolder of the module directory. A
  // `test-classes` folder in it was written by the user's tests, so it is not a queue.
  private val workingDirectoryName: String = "sandbox"

  private def queuesIn(moduleDirectory: os.Path): Seq[os.Path] = {
    val subfolders = if (os.isDir(moduleDirectory)) os.list(moduleDirectory).filter(_.last != workingDirectoryName) else Nil
    (moduleDirectory +: subfolders).map(_ / "test-classes").filter(os.isDir(_))
  }

  /** Calls `action` for every path, even if a call fails. Returns true if the paths were listed and every call returned true. */
  private def applyToEach(paths: Try[Seq[os.Path]])(action: os.Path => Boolean): Boolean =
    paths match {
      case Success(listed) => listed.map(action).forall(identity)
      case Failure(_) => false
    }
}
