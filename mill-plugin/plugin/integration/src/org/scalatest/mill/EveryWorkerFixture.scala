package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.Suite
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

trait EveryWorkerFixture extends JsonOutputFixture with SharedFixtureBuilds { this: Suite & should.Matchers & GivenWhenThen =>

  protected def withEveryWorkerBuild[A](test: EveryWorkerBuild => A): A =
    withFixtureBuild(FixtureName.everyWorker)(build => test(new EveryWorkerBuild(build)))

  private def sharedEveryWorkerBuild(setUp: EveryWorkerBuild => Unit): SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.everyWorker,
      WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src" / "samples").and(WorkspaceReset.noModuleFolders)
    )(build => setUp(new EveryWorkerBuild(build)))

  protected val sharedUnchangedEveryWorkerBuild: SharedFixtureBuild = sharedEveryWorkerBuild(_ => ())

  protected def inSharedEveryWorkerBuild[A](sharedBuild: SharedFixtureBuild)(test: EveryWorkerBuild => A): A = sharedBuild.use(build => test(new EveryWorkerBuild(build)))

  protected def runs(json: JsonNode): Seq[JsonNode] = json.node(NodeKind.Module, "core.test").contents

  protected def ofForkGroup(moduleRuns: Seq[JsonNode], forkGroup: Int): Seq[JsonNode] = moduleRuns.filter(_.forkGroup.contains(forkGroup))

  protected def givenTheModuleHoldsTwoForkGroups(): Unit =
    Given("a module whose first fork group holds suites B1 and B2, and whose second holds A1 and A2")

  protected def shouldRunEachForkGroupInItsOwnWorkers(moduleRuns: Seq[JsonNode], module: Option[ModuleName] = None): Unit = {
    val ofModule = module.fold("")(name => s" of $name")
    Then(s"B1 and B2 ran only in the first fork group's runs$ofModule, and A1 and A2 only in the second's")
    ofForkGroup(moduleRuns, 0).flatMap(_.contentNames).distinct should contain theSameElementsAs Seq("B1", "B2")
    ofForkGroup(moduleRuns, 1).flatMap(_.contentNames).distinct should contain theSameElementsAs Seq("A1", "A2")

    And(s"each fork group$ofModule has one or two runs")
    moduleRuns.map(_.forkGroup).toSet shouldBe Set(Some(0), Some(1))
    Seq(0, 1).foreach(forkGroup => ofForkGroup(moduleRuns, forkGroup).size should (be >= 1 and be <= 2))
  }
}

private final class EveryWorkerBuild(fixtureBuild: FixtureBuild) {

  private val defaultForkGrouping: String = """Seq(Seq("samples.B1", "samples.B2"), Seq("samples.A1", "samples.A2"))"""

  def writeSuite(suite: String, testBody: String): Unit =
    os.write.over(
      fixtureBuild.samples / s"$suite.scala",
      s"""package samples
         |
         |import org.scalatest.funsuite.AnyFunSuite
         |
         |final class $suite extends AnyFunSuite {
         |  test("t") {
         |    $testBody
         |  }
         |}
         |""".stripMargin
    )

  def setForkGrouping(forkGrouping: String): Unit = fixtureBuild.replaceInBuild(defaultForkGrouping, forkGrouping)

  def resultAndJsonOutputOfTestCommand(): (TestCommandResult, JsonNode) = fixtureBuild.resultAndJsonOutputOfTestCommand()

  def eventLogFolders: Seq[os.Path] = fixtureBuild.eventLogFiles.map(_ / os.up)
}
