package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import scala.collection.mutable

/**
 * A build's argument values, each under the name the build gives it, and its sample JVM modules. A test command
 * shortcut runs the test command over those modules with its argument value's arguments. An `-f` without a path names
 * a file in the shortcut's own folder in the workspace's `out` folder.
 */
private[mill] final class TestCommandShortcuts {

  private val argumentValues = mutable.Map.empty[String, Arguments]

  val modules: SampleJvmModules = new SampleJvmModules

  def define(name: String, argumentValue: Arguments): Unit = argumentValues(name) = argumentValue

  def change(name: String)(call: Arguments => Arguments): Unit = define(name, call(argumentValue(name)))

  def argumentValue(name: String): Arguments =
    argumentValues.getOrElse(name, throw new IllegalArgumentException(s"the build defines no argument value $name"))

  def run(shortcut: String): Either[TestCommandFailure, Unit] =
    modules.testCommand.execute(argumentValue(shortcut).forTestCommand(TestCommandShortcuts.folderOf(shortcut))*)
}

private[mill] object TestCommandShortcuts {

  def folderOf(shortcut: String): Path = TestCommandUnderTest.workspaceRoot.resolve("out").resolve(shortcut)
}
