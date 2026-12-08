package org.scalatest.mill

opaque type FixtureName = String

object FixtureName {

  val arguments: FixtureName = "arguments"
  val capturedOutput: FixtureName = "captured-output"
  val jsonOutput: FixtureName = "json-output"
  val libraryWithoutMill: FixtureName = "library-without-mill"
  val millOwnTasks: FixtureName = "mill-own-tasks"
  val modulesTheTestCommandCannotRun: FixtureName = "modules-the-test-command-cannot-run"
  val oneMarkingSuite: FixtureName = "one-marking-suite"
  val onScala33: FixtureName = "scala-3.3"
  val result: FixtureName = "result"
  val severalModules: FixtureName = "several-modules"
  val testCommandShortcut: FixtureName = "test-command-shortcut"
  val withoutPluginOnScala39: FixtureName = "without-plugin-scala-3.9"
  val workerLaunch: FixtureName = "worker-launch"

  extension (name: FixtureName) {
    def value: String = name
  }
}
