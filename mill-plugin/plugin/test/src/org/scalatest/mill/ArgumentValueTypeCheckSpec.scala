package org.scalatest.mill

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ArgumentValueTypeCheckSpec extends AnyWordSpec with should.Matchers {

  "A chain of calls" should {
    "not compile where d follows output letters that do not hold H" in {
      assertTypeError("Scalatest.Consolidation.J.d")
      assertTypeError("Scalatest.Consolidation.P.d")
    }

    "not compile where a filtering character follows P alone" in {
      assertTypeError("Scalatest.Consolidation.P.c")
    }

    "not compile where it gives P to .f without a path" in {
      assertTypeError("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.P)""")
      assertTypeError("""Scalatest.Consolidation.select("core.it").fileReporter(Scalatest.Consolidation.P)""")
    }

    "not compile where it combines output letters that cannot be combined" in {
      assertTypeError("Scalatest.Consolidation.J.H")
      assertTypeError("Scalatest.Consolidation.J.P")
      assertTypeError("Scalatest.Consolidation.H.J")
    }

    "not compile where its first select is given no module selector" in {
      assertTypeError("Scalatest.Consolidation.select()")
    }

    "compile where it gives characters that its output letters take" in {
      assertCompiles("Scalatest.Consolidation.P.H.w")
      assertCompiles("Scalatest.Consolidation.H.P.d")
      assertCompiles("Scalatest.Consolidation.J.c")
    }

    "compile where it gives .o the output letters it takes" in {
      assertCompiles("""Scalatest.Consolidation.select("core.it").o(Scalatest.Consolidation.P)""")
      assertCompiles("""Scalatest.Consolidation.select("core.it").o(Scalatest.Consolidation.H.P)""")
    }

    "compile where it gives P to .f with a path" in {
      assertCompiles("""Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.P, "progress.txt")""")
    }

    "compile where it gives .f an os-lib path" in {
      assertCompiles("""{
        val path: os.Path = ???
        val subPath: os.SubPath = ???
        Scalatest.Consolidation.select("core.it").f(Scalatest.Consolidation.J, path).fileReporter(subPath, Scalatest.Consolidation.H)
      }""")
    }

    "compile where its first select is given a test module by its reference" in {
      assertCompiles("""{
        val core: mill.javalib.TestModule = ???
        Scalatest.Consolidation.select(core)
      }""")
    }

    "compile where a later select is given test modules by their references" in {
      assertCompiles("""{
        val core: mill.javalib.TestModule = ???
        val util: mill.javalib.TestModule = ???
        Scalatest.Consolidation.select("__.test").select(core, util)
      }""")
    }
  }
}
