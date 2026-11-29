package samples

import org.scalatest.funspec.AnyFunSpec

final class StackSpec extends AnyFunSpec {
  describe("A stack") {
    it("pushes") {
      assert(List(1).size == 1)
    }

    it("pops") {
      fail("the stack is empty")
    }
  }
}
