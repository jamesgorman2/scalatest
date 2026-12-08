package org.scalatest.mill

import org.scalatest.matchers.should

trait TestCommandShortcutBuilds extends FixtureBuilds { this: should.Matchers =>

  protected def defineShortcut(build: FixtureBuild, shortcut: String, argumentsCode: String): Unit =
    build.appendToBuild(
      Seq(
        s"object $shortcut extends org.scalatest.mill.TestCommandShortcut {",
        "  import org.scalatest.mill.Scalatest.Consolidation",
        "",
        s"  def arguments: Consolidation.Arguments = $argumentsCode",
        "}"
      ).mkString("\n")
    )
}
