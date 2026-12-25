package org.scalatest.mill

import java.util.concurrent.atomic.AtomicBoolean
import org.scalatest.Assertions.fail
import scala.collection.mutable

/** A build that a scenario's `Given` steps describe, and the evaluation of `scalatest/test` that Priya is running in it. */
private[mill] final class ScalatestCommandWorld private (workspace: os.Path) extends ScalatestTestDriver {

  val build: ScenarioBuild = new ScenarioBuild(workspace)

  val files: WorkspaceFiles = new WorkspaceFiles(workspace)

  private var selectedModules: Seq[String] = Nil

  private var moduleWhoseTestsDoNotStart: Option[String] = None

  private val modulesWhoseTestsEndFirst = mutable.LinkedHashSet.empty[String]

  /** Add each JVM test module, holding one suite with one test, which succeeds. */
  def addJvmTestModules(modules: Seq[String]): Unit =
    modules.foreach(module => build.addTestModule(module, ScenarioTestModule(suites = Seq(ScalatestCommandWorld.onlySuiteOf(module)))))

  /** Add the test to the module's first suite. */
  def addTest(module: String, test: SampleTest): Unit =
    build.changeTestModule(module) { testModule =>
      val suite = testModule.suites.head
      testModule.copy(suites = suite.copy(tests = suite.tests :+ test) +: testModule.suites.tail)
    }

  /** The folder that the last `scalatest/test` gave the module, which holds its workers' files. A `ConsolidatedTest` module's is elsewhere. */
  def moduleDirectory(module: String): os.Path = workspace / "out" / "org.scalatest.mill.ConsolidatedScalatestModule" / "test.dest" / module

  /**
   * The text of each file in `moduleDirectory`, and in every folder inside it. It is empty where there is no such folder, as
   * after a command that ran only a `ConsolidatedTest` module.
   */
  def filesInTheModuleDirectory(module: String): Map[os.SubPath, String] = {
    val folder = moduleDirectory(module)
    if (os.exists(folder)) os.walk(folder).filter(os.isFile(_)).map(file => file.subRelativeTo(folder) -> os.read(file)).toMap
    else Map.empty
  }

  /** How many times the last command ran each test that it ran, by `<suite>.<test>`. */
  def timesEachTestRan: Map[String, Int] = build.timesEachTestRan.map((name, times) => s"${ name.suite }.${ name.test }" -> times)

  /** Select the modules. `finishScalatestTest` runs `scalatest/test` on them, so that a later `Given` step can still change what happens in it. */
  override def startScalatestTestOn(modules: Seq[String]): Unit = {
    modules.foreach(build.testModule)
    selectedModules = modules
  }

  /** Run `scalatest/test` on the modules it was started on, writing its JSON output to `report`. */
  def finishScalatestTest(report: String): CommandRun = scalatestTestWritingJsonOutput(report, selectedModules)

  def scalatestTestWritingJsonOutput(report: String, selectors: Seq[String], arguments: Seq[String] = Nil, keepGoing: Boolean = false): CommandRun =
    build.run(Seq("scalatest/test") ++ selectors ++ Seq("-fJ", files.pathOf(report).toString) ++ arguments, keepGoing)

  /** Have Mill's evaluation throw before the tests of the selected module start. Only one module can be left so. */
  def leaveTestsNotStarted(module: String): Unit = {
    requireSelected(module)
    moduleWhoseTestsDoNotStart.foreach(other => throw new IllegalArgumentException(s"the tests of $other are already the ones that do not start"))
    moduleWhoseTestsDoNotStart = Some(module)
  }

  /** Have Mill's evaluation throw only once each test of the selected module has run. */
  def endTestsFirst(module: String): Unit = {
    requireSelected(module)
    modulesWhoseTestsEndFirst += module
  }

  /**
   * Finish `scalatest/test` with Mill's evaluation of the selected modules' tests throwing. Fail where a test that should
   * have run first did not run, or where no task threw.
   *
   * @param thrown what a task throws, which must be fatal, such as an `OutOfMemoryError`: Mill's evaluation does not
   *               throw what else a task throws. Its message is part of the message of what the evaluation throws.
   */
  def finishScalatestTestWithTheEvaluationThrowing(report: String, thrown: Throwable): CommandRun = {
    val throwing = moduleWhoseTestsDoNotStart
      .orElse(selectedModules.find(module => !modulesWhoseTestsEndFirst(module) && build.testModule(module).compiles))
      .getOrElse(throw new IllegalArgumentException("the evaluation throws in the compile of a selected module that compiles and whose tests do not end first, and there is none"))
    val testsToEndFirst = for {
      module <- modulesWhoseTestsEndFirst.toSeq
      suite <- build.testModule(module).suites
      test <- suite.tests
    } yield SampleTestName(suite.name, test.name)
    val hasThrown = new AtomicBoolean(false)
    build.changeTestModule(throwing)(_.copy(beforeCompile = () => {
      testsToEndFirst.foreach(build.awaitTest)
      hasThrown.set(true)
      throw thrown
    }))
    val run = finishScalatestTest(report)
    val testsThatDidNotRun = testsToEndFirst.filterNot(build.testsRun)
    if (testsThatDidNotRun.nonEmpty) fail(s"${ testsThatDidNotRun.map(name => s"${ name.suite }.${ name.test }").mkString(", ") } did not run before Mill's evaluation threw")
    if (!hasThrown.get) fail(s"Mill's evaluation did not throw, because it did not compile $throwing")
    run
  }

  private def requireSelected(module: String): Unit = require(selectedModules.contains(module), s"scalatest/test is not running on $module")
}

private[mill] object ScalatestCommandWorld {

  /** Make a world whose workspace is deleted once `scenario` ends. */
  def within[A](scenario: ScalatestCommandWorld => A): A =
    TemporaryFolder.within("scalatest-mill-")(workspace => scenario(new ScalatestCommandWorld(workspace)))

  /** The suite of a module whose suites a scenario does not name, such as `CoreSuite` for `core.test`. */
  private def onlySuiteOf(module: String): SampleSuite =
    SampleSuite(s"${ module.takeWhile(_ != '.').capitalize }Suite", Seq(SampleTest("succeeds")))
}
