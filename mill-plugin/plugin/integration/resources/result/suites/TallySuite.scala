package samples

import org.scalatest.funsuite.AnyFunSuite

final class TallySuite extends AnyFunSuite {
  test("counts") {
    assert(List(1, 2).size == 2)
  }
}
