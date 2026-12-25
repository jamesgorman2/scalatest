package org.scalatest.mill

import mill.api.Discover
import mill.api.DynamicModule
import mill.api.Module
import mill.api.ModuleCtx
import mill.api.Result
import mill.api.Task
import mill.api.Task.Simple as T
import mill.javalib.Dep
import mill.javalib.api.CompilationResult
import mill.util.TokenReaders.*
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import org.scalatest.mill.modules.dependencies.ResolvedDependency.pluginScalaTestVersion
import scala.collection.mutable

/**
 * A JVM test module as a scenario describes it. A scenario can change it between two commands.
 *
 * @param suites           the suites that the module holds
 * @param testArgsDefault  the module's own ScalaTest arguments
 * @param forkGroups       the names of the suites in each fork group, or `None` where they are all in one
 * @param dependencies     the module's `mvnDeps`, as `<organization>:<artifact>:<version>`. `SampleBuild`'s repository
 *                         holds only this fork's core, so any other library does not resolve.
 * @param compileFailure   the message that the module's compile fails with, or `None` where it succeeds
 * @param beforeCompile    what the module's compile does first, which can wait for a test or throw
 * @param discoveryFailure the message of the exception that Mill's test discovery throws, or `None` where it succeeds
 */
private[mill] final case class ScenarioTestModule(
    suites: Seq[SampleSuite] = Nil,
    testArgsDefault: Seq[String] = Nil,
    forkGroups: Option[Seq[Seq[String]]] = None,
    dependencies: Seq[String] = Seq(ScenarioTestModule.scalatestOfThisRelease),
    compileFailure: Option[String] = None,
    beforeCompile: () => Unit = () => (),
    discoveryFailure: Option[String] = None
) {

  /** Whether the module's compile starts and gives no failure. It does not start where a dependency does not resolve. */
  def compiles: Boolean = compileFailure.isEmpty && dependencies.forall(_ == ScenarioTestModule.scalatestOfThisRelease)
}

private[mill] object ScenarioTestModule {

  val scalatestOfThisRelease: String =
    s"${ pluginScalaTestVersion.organization.value }:${ pluginScalaTestVersion.name.value }:${ pluginScalaTestVersion.version.value }"
}

/** A sample build that starts without modules. A scenario's `Given` steps add them, by the names that the steps give. */
private[mill] final class ScenarioBuild(workspace: os.Path) extends SampleBuild(workspace) with DynamicModule {

  private val outerModules = mutable.LinkedHashMap.empty[String, OuterModule]

  private val consolidatedTests = mutable.LinkedHashMap.empty[String, Module]

  override def moduleDirectChildren: Seq[Module] = (outerModules.values ++ consolidatedTests.values).toSeq

  /** Add a JVM module, such as `core`, that is not a test module. */
  def addModule(name: String): Unit = outerModule(name)

  /** Add a JVM test module, such as `core.test`, and the module `core` that holds it. */
  def addTestModule(name: String, testModule: ScenarioTestModule): Unit = {
    val (outer, inner) = split(name)
    outerModule(outer).add(inner, testModule)
  }

  def testModule(name: String): ScenarioTestModule = innerTestModule(name).described

  def changeTestModule(name: String)(change: ScenarioTestModule => ScenarioTestModule): Unit = innerTestModule(name).change(change)

  /** Add a `ConsolidatedTest` module, which `run(Seq(name))` runs. `arguments` is evaluated as the module runs. */
  def addConsolidatedTest(name: String, arguments: => Arguments): Unit =
    consolidatedTests.update(name, new ScenarioConsolidatedTest(() => arguments)(using ScenarioBuild.contextOf(name, moduleNestedCtx)))

  private def outerModule(name: String): OuterModule =
    outerModules.getOrElseUpdate(
      name, {
        given ModuleCtx = ScenarioBuild.contextOf(name, moduleNestedCtx)
        new OuterModule {}
      }
    )

  private def innerTestModule(name: String): OuterModule#InnerTestModule = {
    val (outer, inner) = split(name)
    outerModules.get(outer).flatMap(_.testModuleNamed(inner)).getOrElse(throw new IllegalArgumentException(s"the build does not have the test module $name"))
  }

  private def split(testModule: String): (String, String) =
    testModule.split('.') match {
      case Array(outer, inner) => (outer, inner)
      case _ => throw new IllegalArgumentException(s"$testModule is not the name of a test module in an outer module, such as core.test")
    }

  // `Discover[this.type]` finds only modules that are members, not those that a scenario adds.
  lazy val millDiscover: Discover =
    new Discover(Seq(Discover[this.type], Discover[OuterModule], Discover[OuterModule#InnerTestModule], Discover[ScenarioConsolidatedTest]).map(_.classInfo).reduce(_ ++ _))
}

private object ScenarioBuild {

  /** The context of a module that is named at run time. Mill otherwise takes a module's name from its definition. */
  def contextOf(name: String, enclosing: ModuleCtx.Nested): ModuleCtx =
    ModuleCtx.makeNested(using sourcecode.Enclosing(name), summon, summon, summon, enclosing)
}

private final class ScenarioConsolidatedTest(assembled: () => Arguments)(using ModuleCtx) extends ConsolidatedTest {
  def arguments: Arguments = assembled()
}

// This and `InnerTestModule` are traits because a `ModuleCtx` that a class takes would also become that of its tasks.
private trait OuterModule extends SampleModule with DynamicModule {

  private val testModules = mutable.LinkedHashMap.empty[String, InnerTestModule]

  override def moduleDirectChildren: Seq[Module] = testModules.values.toSeq

  def add(name: String, described: ScenarioTestModule): Unit = {
    given ModuleCtx = ScenarioBuild.contextOf(name, moduleNestedCtx)
    testModules.update(name, new InnerTestModule(described) {})
  }

  def testModuleNamed(name: String): Option[InnerTestModule] = testModules.get(name)

  trait InnerTestModule(initially: ScenarioTestModule) extends SampleTests {

    private var current = initially

    def described: ScenarioTestModule = current

    def change(changed: ScenarioTestModule => ScenarioTestModule): Unit = current = changed(current)

    override def suites: Seq[SampleSuite] = current.suites

    override def discoveryFailure: Option[String] = current.discoveryFailure

    override def testArgsDefault: T[Seq[String]] = Task.Input { current.testArgsDefault }

    override def mvnDeps: T[Seq[Dep]] = Task.Input { current.dependencies.map(Dep.parse) }

    def forkGroups: T[Option[Seq[Seq[String]]]] = Task.Input { current.forkGroups }

    override def testForkGrouping: T[Seq[Seq[String]]] = Task {
      forkGroups().fold(super.testForkGrouping())(_.map(_.map(SampleSuite(_, Nil).className)))
    }

    override def compiledDataHash: T[Int] = Task.Input { current.hashCode }

    override def compile: T[CompilationResult] = Task {
      compiledDataHash()
      val compiled = super.compile()
      current.beforeCompile()
      current.compileFailure.fold(Result.Success(compiled))(Result.Failure(_))
    }
  }
}
