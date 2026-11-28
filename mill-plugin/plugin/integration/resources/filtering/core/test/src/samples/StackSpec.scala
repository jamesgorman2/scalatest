package samples

import org.scalatest.funspec.AnyFunSpec

final class StackSpec extends AnyFunSpec {

  describe("A stack") {
    it("pushes") {
      note("pushed")
    }

    it("pops") {
      info("checked")
      markup("popped")
      note("noted")
      fail("the stack is empty")
    }

    ignore("peeks") {}

    it("clears") {
      pending
    }
  }

  describe("A set") {
    describe("when empty") {
      it("has size 0") {}
    }
  }
}
