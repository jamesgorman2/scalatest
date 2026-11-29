package samples

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.scalatest.funsuite.AnyFunSuite

final class StackSuite extends AnyFunSuite {

  // Each marker records that its test ran, for runs where the test command writes no output.
  private def markers: Path = Files.createDirectories(Paths.get(sys.env("MILL_WORKSPACE_ROOT"), "markers"))

  test("pushes") {
    Files.write(markers.resolve("StackSuite.pushes"), Array.emptyByteArray)
  }

  test("pops") {
    Files.write(markers.resolve("StackSuite.pops"), Array.emptyByteArray)
    fail("the stack is empty")
  }
}
