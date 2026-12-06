package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

trait ResultFixture extends SharedFixtureBuilds { this: Suite & should.Matchers =>

  protected val sharedResultBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.result, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src" / "samples"))(_ => ())
}
