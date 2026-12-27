package samples

import org.scalatest.funsuite.AnyFunSuite

final class FailingSuite extends AnyFunSuite {
  test("fails") {
    fail("fails as the scenario asks")
  }

  test("follows the failed test") {}
}
