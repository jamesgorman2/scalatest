package samples

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.scalatest.Outcome
import org.scalatest.funsuite.AnyFunSuite

abstract class LaunchedSuite(module: String, waitsFor: Option[String] = None, fails: Boolean = false) extends AnyFunSuite {

  override def withFixture(test: NoArgTest): Outcome = {
    info(s"user.dir=${System.getProperty("user.dir")}")
    info(s"launched=${test.configMap.getOrElse("launched", "absent")}")
    super.withFixture(test)
  }

  test("t") {
    println(s"stdout of $module $suiteName")
    System.err.println(s"stderr of $module $suiteName")
    waitsFor.foreach(waitForSuite)
    if (fails) fail(s"$module $suiteName fails")
  }

  private def marker(suite: String): Path = Paths.get(sys.props("markers")).resolve(s"$module.$suite")

  private def waitForSuite(otherSuite: String): Unit = {
    Files.createDirectories(marker(suiteName).getParent)
    Files.write(marker(suiteName), Array.emptyByteArray)
    val deadline = System.nanoTime() + 30L * 1000 * 1000 * 1000
    while (!Files.exists(marker(otherSuite)) && System.nanoTime() < deadline) {
      Thread.sleep(50)
    }
    assert(Files.exists(marker(otherSuite)), s"$otherSuite did not start within 30 seconds")
  }
}
