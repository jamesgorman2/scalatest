package org.scalatest.mill

import mill.api.Discover
import mill.util.TokenReaders.*
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class SampleBuildSpec extends AnyWordSpec with should.Matchers {

  "A SampleBuild" when {
    "it runs a second command" should {
      "run the suites that a module has by then" in {
        SampleBuild.within(new BuildWithSuitesThatChange(_)) { build =>
          build.appSuites = Seq(SampleSuite("StackSuite", Seq(SampleTest("pushes", failureMessage = Some("the stack was full")))))
          build.scalatestTest("app.test").result shouldBe Left("scalatest/test: The tests of app.test failed")

          build.appSuites = Seq(SampleSuite("StackSuite", Seq(SampleTest("pushes"))))
          build.scalatestTest("app.test").result shouldBe Right(())
        }
      }

      "give only the tests that the second command ran" in {
        SampleBuild.within(new BuildWithSuitesThatChange(_)) { build =>
          build.scalatestTest("core.test")
          build.testsRun shouldBe Set(SampleTestName("QueueSuite", "polls"))

          build.scalatestTest("app.test")
          build.testsRun shouldBe Set(SampleTestName("StackSuite", "pushes"))
        }
      }
    }
  }
}

private final class BuildWithSuitesThatChange(workspace: os.Path) extends SampleBuild(workspace) {

  var appSuites: Seq[SampleSuite] = Seq(SampleSuite("StackSuite", Seq(SampleTest("pushes"))))

  object app extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = appSuites
    }
  }

  object core extends SampleModule {
    object test extends SampleTests {
      override def suites: Seq[SampleSuite] = Seq(SampleSuite("QueueSuite", Seq(SampleTest("polls"))))
    }
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
