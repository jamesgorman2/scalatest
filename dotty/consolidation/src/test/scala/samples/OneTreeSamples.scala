package samples

import org.scalatest.ConfigMapWrapperSuite
import org.scalatest.DoNotDiscover
import org.scalatest.Suites
import org.scalatest.WrapWith
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.funsuite.AnyFunSuite

final class NestingSuite extends Suites(new NestedSuite)

@DoNotDiscover
final class NestedSuite extends AnyFunSuite {

  test("adds") {
    assert(1 + 1 == 2)
  }
}

final class OutcomesSpec extends AnyFunSpec {

  describe("A calculator") {
    describe("when adding") {
      it("adds") {
        assert(1 + 1 == 2)
      }
      it("fails") {
        assert(1 + 1 == 3)
      }
      it("cancels") {
        cancel("no database")
      }
      ignore("is ignored") {
        assert(1 + 1 == 2)
      }
      it("is pending") {
        pending
      }
    }
  }

  describe("A queue") {
    pending
  }
}

@WrapWith(classOf[ConfigMapWrapperSuite])
final class WrappedSpec(configMap: Map[String, Any]) extends AnyFunSpec {

  describe("A wrapped scope") {
    it("succeeds") {
      assert(configMap.isEmpty)
    }
    it("also succeeds") {
      assert(configMap.get("db").isEmpty)
    }
  }
}
