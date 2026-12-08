package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

trait RefusedShortcutBuilds extends TestCommandShortcutBuilds with SharedFixtureBuilds { this: Suite & should.Matchers =>

  protected val refusalBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.testCommandShortcut, WorkspaceReset.onlyTheBuildFile)(requireShortcutsLikeTheRefusedOnesCompile)
}
