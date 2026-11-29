package samples

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.scalatest.funsuite.AnyFunSuite

final class CalculatorSuite extends AnyFunSuite {

  // The marker records that the test ran, for runs where the test command writes no output.
  private def markers: Path = Files.createDirectories(Paths.get(sys.env("MILL_WORKSPACE_ROOT"), "markers"))

  test("adds two numbers") {
    Files.write(markers.resolve("CalculatorSuite.addsTwoNumbers"), Array.emptyByteArray)
    println("dividing now")
    assert(1 + 1 == 2)
  }
}
