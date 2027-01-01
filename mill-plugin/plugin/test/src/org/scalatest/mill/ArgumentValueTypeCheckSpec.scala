package org.scalatest.mill

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ArgumentValueTypeCheckSpec extends AnyWordSpec with should.Matchers {

  "A chain of calls" should {
    "not compile where d follows a reporter that does not write human-readable output" in {
      assertTypeError("Scalatest.Consolidation.J.d")
      assertTypeError("Scalatest.Consolidation.P.d")
      assertTypeError("Scalatest.Consolidation.P.t.d")
    }

    "not compile where t follows a reporter that does not write progress output" in {
      assertTypeError("Scalatest.Consolidation.H.t")
      assertTypeError("Scalatest.Consolidation.J.t")
    }

    "not compile where a filtering option follows P without H" in {
      assertTypeError("Scalatest.Consolidation.P.c")
      assertTypeError("Scalatest.Consolidation.P.t.c")
    }

    "not compile where it gives H with P and t to .o" in {
      assertTypeError("""Scalatest.Consolidation.select("core.it").o(Scalatest.Consolidation.H.P.t)""")
      assertTypeError("""Scalatest.Consolidation.select("core.it").stdoutReporter(Scalatest.Consolidation.H.P.t)""")
    }

    "not compile where it gives P to .f without a path" in {
      assertTypeError("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.P)""")
      assertTypeError("""Scalatest.Consolidation.select("core.it").fileReporter(Scalatest.Consolidation.P)""")
      assertTypeError("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.P.t)""")
    }

    "not compile where it combines reporters that cannot be combined" in {
      assertTypeError("Scalatest.Consolidation.J.H")
      assertTypeError("Scalatest.Consolidation.J.P")
      assertTypeError("Scalatest.Consolidation.H.J")
    }

    "not compile where its first select is given no module selector" in {
      assertTypeError("Scalatest.Consolidation.select()")
    }

    "compile where it gives P to .f with a path" in {
      assertCompiles("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.P, "progress.txt")""")
    }
  }
}
