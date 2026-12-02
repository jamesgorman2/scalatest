package samples

import org.scalatest.funsuite.AnyFunSuite

object EscapeSuite {
  val message: String = "tab\t quote\" slash\\ bell\u0007 é 😀 lone\uD800 end"
}

final class EscapeSuite extends AnyFunSuite {

  test("escapes") {
    info(EscapeSuite.message)
  }
}
