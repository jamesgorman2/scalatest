package org.scalatest.mill

import mill.api.Discover
import mill.api.Task
import mill.api.Task.Simple as T
import mill.javalib.Dep
import mill.util.TokenReaders.*
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputOfTheCheckSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with JvmTestModulesSteps
    with ScalatestTestSteps
    with MillsConsoleSteps {

  private def checkingWroteTheLine(keyword: String => Unit, world: ModuleScalatestTestCannotRunWorld, module: String, line: String): Unit = {
    keyword(s"checking `$module` wrote the line `$line`")
    world.checkingWrites(module, line)
  }

  private def whenScalatestTestFindsThatItCannotRun(world: ModuleScalatestTestCannotRunWorld, module: String): Unit = {
    When(s"`scalatest/test` finds that it cannot run `$module`, which does not depend on the release of this fork that the Mill plugin belongs to")
    world.finishScalatestTest()
  }

  Feature("Output of the check") {
    Scenario("Output of the check reaches Mill's console where `scalatest/test` cannot run a module") {
      SampleBuild.within(new BuildWithAModuleScalatestTestCannotRun(_)) { build =>
        val world = new ModuleScalatestTestCannotRunWorld(build)
        theBuildHasTheJvmTestModules(Given, world.addJvmTestModules, "app.test", "lib.test")
        priyaIsRunningScalatestTestOn(And, world, "app.test")
        checkingWroteTheLine(And, world, "app.test", "resolving app.test")

        whenScalatestTestFindsThatItCannotRun(world, "app.test")

        millsConsoleShouldShowTheLine(Then, world, "resolving app.test")
      }
    }
  }
}

private final class ModuleScalatestTestCannotRunWorld(build: BuildWithAModuleScalatestTestCannotRun)
    extends JvmTestModulesDriver
    with ScalatestTestDriver
    with MillsConsoleDriver {

  private var selectedModules: Seq[String] = Nil

  private var run: Option[CommandRun] = None

  override def startScalatestTestOn(modules: Seq[String]): Unit = selectedModules = modules.map(jvmTestModuleOfTheBuild(_).value)

  def checkingWrites(module: String, line: String): Unit = {
    require(module == "app.test", s"the check of $module does not write")
    build.lineThatCheckingAppTestWrites = Some(line)
  }

  def finishScalatestTest(): Unit = run = Some(build.scalatestTest(selectedModules*))

  override def millsConsoleLines: Seq[String] =
    run.toSeq.flatMap(ended => ended.stdout.linesIterator ++ ended.stderr.linesIterator)
}

private final class BuildWithAModuleScalatestTestCannotRun(workspace: os.Path) extends SampleBuild(workspace) {

  @volatile var lineThatCheckingAppTestWrites: Option[String] = None

  object app extends SampleModule {
    object test extends SampleTests {
      override def mvnDeps: T[Seq[Dep]] = Task { Seq.empty[Dep] }
      override def testArgsDefault: T[Seq[String]] = Task {
        lineThatCheckingAppTestWrites.foreach(Task.log.info(_))
        Seq.empty[String]
      }
    }
  }

  object lib extends SampleModule {
    object test extends SampleTests
  }

  lazy val millDiscover: Discover = Discover[this.type]
}
