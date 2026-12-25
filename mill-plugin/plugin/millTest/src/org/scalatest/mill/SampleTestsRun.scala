package org.scalatest.mill

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import scala.annotation.tailrec
import scala.concurrent.duration.Deadline
import scala.concurrent.duration.DurationInt

/**
 * The tests that the test workers of one command have run. Each is a file in `folder`, because each worker is its own
 * process. The file holds one byte for each time the test ran.
 */
private[mill] final class SampleTestsRun(folder: os.Path) {

  def all: Set[SampleTestName] = timesEachRan.keySet

  def timesEachRan: Map[SampleTestName, Int] =
    if (os.exists(folder)) os.walk(folder).filter(os.isFile(_)).map(file => nameOf(file) -> os.size(file).toInt).toMap
    else Map.empty

  def clear(): Unit = os.remove.all(folder)

  def record(test: SampleTestName): Unit = os.write.append(fileOf(test), ".", createFolders = true)

  def await(test: SampleTestName): Unit = awaitUntil(Deadline.now + 30.seconds, test)

  @tailrec
  private def awaitUntil(deadline: Deadline, test: SampleTestName): Unit =
    if (!os.exists(fileOf(test))) {
      if (deadline.isOverdue()) throw new IllegalStateException(s"${ test.suite }.${ test.test } did not run")
      Thread.sleep(10)
      awaitUntil(deadline, test)
    }

  private def fileOf(test: SampleTestName): os.Path = folder / encoded(test.suite) / encoded(test.test)

  private def nameOf(file: os.Path): SampleTestName = SampleTestName(decoded((file / os.up).last), decoded(file.last))

  private def encoded(name: String): String = URLEncoder.encode(name, StandardCharsets.UTF_8)

  private def decoded(name: String): String = URLDecoder.decode(name, StandardCharsets.UTF_8)
}
