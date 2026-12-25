package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Workers

@Workers
final class WorkerEndedWithoutResultSpec extends AnyFreeSpec with should.Matchers with ResultFixture {

  "A JVM worker whose test calls System.exit(0)" - {
    "aborts its run, so scalatest/test does not report that no tests matched" in {
      val result = sharedResultBuild.use { build =>
        build.addSuites("ExitSuite")
        build.runScalatestTest("core.test", "--", "-s", "samples.ExitSuite")
      }

      withClue(result.debugString) {
        result.consoleText should include("*** RUN ABORTED ***")
        result.consoleText should not include "no tests matched"
      }
    }
  }
}
