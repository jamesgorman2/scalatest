package samples

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import org.scalatest.funsuite.AnyFunSuite
import scala.jdk.CollectionConverters.*
import scala.util.Using

// For a module with test parallelism and several fork groups, one of which holds FailingSuite.
abstract class SlowSuite extends AnyFunSuite {

  // Mill 1.3.1 starts a worker in <fork group>/worker-<i>/sandbox, and keeps one file for each class that no worker has
  // taken in <fork group>/test-classes.
  private val queue: Path = Paths.get("").toAbsolutePath.getParent.getParent.resolve("test-classes")

  // Reached only where nothing empties the queue.
  private val longestWaitSeconds: Long = 60

  test("lasts until its fork group's queue is empty or holds FailingSuite") {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(longestWaitSeconds)
    while (!mayEnd && System.nanoTime() < deadline) {
      Thread.sleep(20)
    }
  }

  // After its first class, a worker takes the waiting classes in order of name, so FailingSuite before any SlowSuite<nn>.
  // A class must end while FailingSuite waits, or every worker could be in a class that waits for its failure.
  private def mayEnd: Boolean = {
    val waiting = waitingTestClasses
    waiting.isEmpty || waiting.contains(classOf[FailingSuite].getName)
  }

  private def waitingTestClasses: Set[String] =
    Using.resource(Files.list(queue))(_.iterator.asScala.map(_.getFileName.toString).toSet)
}

final class EarlySlowSuite1 extends SlowSuite

final class EarlySlowSuite2 extends SlowSuite

final class EarlySlowSuite3 extends SlowSuite

final class SlowSuite01 extends SlowSuite

final class SlowSuite02 extends SlowSuite

final class SlowSuite03 extends SlowSuite

final class SlowSuite04 extends SlowSuite

final class SlowSuite05 extends SlowSuite

final class SlowSuite06 extends SlowSuite

final class SlowSuite07 extends SlowSuite

final class SlowSuite08 extends SlowSuite

final class SlowSuite09 extends SlowSuite

final class SlowSuite10 extends SlowSuite
