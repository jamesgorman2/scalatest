package samples

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import org.scalatest.funsuite.AnyFunSuite
import scala.jdk.CollectionConverters.*
import scala.util.Using

// Only for a module that has test parallelism and several fork groups, one of which contains FailingSuite.
abstract class SlowSuite extends AnyFunSuite {

  // Mill 1.3.1 starts a worker in <fork group>/worker-<i>/sandbox. The queue is the folder <fork group>/test-classes, which
  // contains one file for each class that no worker has taken.
  private val queue: Path = Paths.get("").toAbsolutePath.getParent.getParent.resolve("test-classes")

  // The test waits this long only if nothing empties the queue.
  private val maxWaitSeconds: Long = 60

  test("runs until its fork group's queue is empty or contains FailingSuite") {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(maxWaitSeconds)
    while (!canEnd && System.nanoTime() < deadline) {
      Thread.sleep(20)
    }
  }

  // A slow class must end while FailingSuite is waiting. Otherwise, every worker could be running a class that ends only
  // after FailingSuite fails, and no worker would be free to run FailingSuite.
  //
  // The SlowSuite<nn> classes still do not run before FailingSuite. After its first class, a worker takes the waiting
  // classes in order of name, and FailingSuite comes before them.
  private def canEnd: Boolean = {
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
