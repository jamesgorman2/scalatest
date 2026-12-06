package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Workers

@Workers
final class WorkerEndedWithoutResultSpec extends AnyFreeSpec with should.Matchers with SharedFixtureBuilds {

  private val resultBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.result, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src" / "samples"))(_ => ())

  "A JVM worker whose test calls System.exit(0)" - {
    "reaches the test command as having ended without writing its result, so its class glob gets no error for reaching no test result" in {
      val result = resultBuild.use { build =>
        build.addSuites("ExitSuite")
        build.runTestCommand("core.test", "--", "samples.ExitSuite")
      }

      withClue(result.debugString) {
        result.consoleText should not include noTestMatchedMessageStart
      }
    }
  }
}
