package org.scalatest.mill

import org.scalatest.exceptions.TestFailedException
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ScalatestCommandWorldSpec extends AnyWordSpec with should.Matchers {

  "A ScalatestCommandWorld" when {
    "the tests that should end before Mill's evaluation throws never run" should {
      "fail, naming them" in {
        ScalatestCommandWorld.within { world =>
          world.addJvmTestModules(Seq("core.test", "api.test"))
          world.build.changeTestModule("core.test")(_.copy(compileFailure = Some("Compilation failed")))
          // The compile of `api.test`, which would wait 30 seconds for the tests of `core.test`, then does not start.
          world.build.changeTestModule("api.test")(_.copy(dependencies = Seq("com.example:absent_3:0.0.1")))
          world.startScalatestTestOn(Seq("core.test", "api.test"))
          world.endTestsFirst("core.test")
          world.leaveTestsNotStarted("api.test")

          val failure = intercept[TestFailedException] {
            world.finishScalatestTestWithTheEvaluationThrowing("report.json", new OutOfMemoryError("evaluator lost"))
          }
          failure.getMessage should include("CoreSuite.succeeds")
        }
      }
    }

    "the module whose compile should make Mill's evaluation throw never compiles" should {
      "fail, naming the module" in {
        ScalatestCommandWorld.within { world =>
          world.addJvmTestModules(Seq("core.test", "api.test"))
          world.build.changeTestModule("api.test")(_.copy(dependencies = Seq("com.example:absent_3:0.0.1")))
          world.startScalatestTestOn(Seq("core.test", "api.test"))
          world.leaveTestsNotStarted("api.test")

          val failure = intercept[TestFailedException] {
            world.finishScalatestTestWithTheEvaluationThrowing("report.json", new OutOfMemoryError("evaluator lost"))
          }
          failure.getMessage should include("api.test")
        }
      }
    }
  }
}
