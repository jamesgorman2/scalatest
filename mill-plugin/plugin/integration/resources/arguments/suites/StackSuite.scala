package samples

import java.nio.file.Files
import java.nio.file.Paths
import org.scalatest.funsuite.AnyFunSuite

final class StackSuite extends AnyFunSuite {
  test("pushes") {
    // The marker records that the test ran, for runs where the test command writes no output.
    val markers = Paths.get(sys.env("MILL_WORKSPACE_ROOT"), "markers")
    Files.createDirectories(markers)
    Files.write(markers.resolve("StackSuite.pushes"), Array.emptyByteArray)
  }

  test("pops") {
    fail("the stack is empty")
  }
}
