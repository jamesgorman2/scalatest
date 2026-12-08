package org.scalatest.mill

import org.scalatest.matchers.should

trait TestCommandShortcutBuilds extends FixtureBuilds { this: should.Matchers =>

  /** @param arguments the chain of calls that sets the shortcut's arguments, which can name `Consolidation` */
  protected def defineShortcut(build: FixtureBuild, shortcut: String, arguments: String): Unit =
    build.appendToBuild(
      Seq(
        s"object $shortcut extends org.scalatest.mill.TestCommandShortcut {",
        "  import org.scalatest.mill.Scalatest.Consolidation",
        "",
        s"  def arguments = $arguments",
        "}"
      ).mkString("\n")
    )

  protected def runMill(build: FixtureBuild, arguments: String*): TestCommandResult = TestCommandResult(build.eval(arguments))
}
