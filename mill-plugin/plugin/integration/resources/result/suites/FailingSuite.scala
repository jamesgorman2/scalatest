package samples

import org.scalatest.funsuite.AnyFunSuite

final class FailingSuite extends AnyFunSuite {
  test("fails") {
    fail("this test always fails")
  }

  test("follows the failed test") {}
}
