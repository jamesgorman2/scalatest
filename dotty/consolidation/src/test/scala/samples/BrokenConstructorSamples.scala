package samples

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.propspec.AnyPropSpec

object BrokenCtorSpec {
  def loadConfig(): Unit = throw new IllegalStateException("no config")
}

final class BrokenCtorSpec extends AnyFunSuite {
  BrokenCtorSpec.loadConfig()

  test("never registered") {}
}

final class SqrtPropSpec extends AnyPropSpec {

  property("sqrt of a square is the root") {
    assert(math.sqrt(9.0) == 3.0)
  }
}
