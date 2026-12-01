package org.scalatest.mill

opaque type FixtureName = String

object FixtureName {

  val arguments: FixtureName = "arguments"
  val capturedOutput: FixtureName = "captured-output"
  val classGlobsAndFrameworkArguments: FixtureName = "class-globs-and-framework-arguments"
  val jsonOutput: FixtureName = "json-output"
  val libraryWithoutMill: FixtureName = "library-without-mill"
  val millOwnTasks: FixtureName = "mill-own-tasks"
  val modulesTheTestCommandCannotRun: FixtureName = "modules-the-test-command-cannot-run"
  val result: FixtureName = "result"
  val severalModules: FixtureName = "several-modules"
  val withoutPluginOnScala39: FixtureName = "without-plugin-scala-3.9"
  val workerLaunch: FixtureName = "worker-launch"

  def onScala(scalaVersion: String): FixtureName = s"scala-$scalaVersion"

  extension (name: FixtureName) {
    def value: String = name
  }
}
