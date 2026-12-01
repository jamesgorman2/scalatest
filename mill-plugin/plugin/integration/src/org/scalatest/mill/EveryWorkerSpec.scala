package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.CoreTag
import org.scalatest.mill.tags.Workers

@Workers
final class EveryWorkerSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with EveryWorkerFixture {

  import WorkerLaunchRun.{
    batchModule,
    modulesRunningNoTest,
    modulesRunningTests,
    modulesUnderTestParallelism,
    modulesWithOneRunPerForkGroup,
    modulesWithoutTestParallelism,
    noClassesModule,
    noGroupsModule,
    parallelModule,
    serialModule
  }

  private lazy val workerLaunch: WorkerLaunchRun =
    sharedFixtureBuild(FixtureName.workerLaunch, WorkspaceReset.onlyTheBuildFile)(_ => ()).use(WorkerLaunchRun.of)

  private def listed(modules: Seq[ModuleName]): String = EnglishList.of(modules.map(_.value))

  private val scalaTestEndOfRunSummaryParts: Seq[String] = Seq("Run completed in", "Tests: succeeded", "*** 1 TEST FAILED ***")

  // Mill 1.3.1 begins its list of failed tests with `<count> tests failed: `.
  private val millFailedTestListPart: String = "tests failed:"

  Feature("Every worker of a JVM module") {

    Scenario("Under test parallelism, each fork group runs its suites in one or two workers of its own", CoreTag) {
      givenTheModuleHoldsTwoForkGroups()
      And("test parallelism is on, and test sandboxing is on by default")
      And(s"the module is $parallelModule")
      And(s"A1's and A2's tests in $parallelModule each wait up to 30 seconds for the other to start")
      And(s"a second module, $serialModule, holds the same fork groups as $parallelModule, with test parallelism off and no test waiting")
      And(s"a third module, $batchModule, is like $serialModule under testBatchFrameworkTasks")
      And(s"a fourth module, $noClassesModule, has test parallelism on and no test class")
      And(s"a fifth module, $noGroupsModule, is under testBatchFrameworkTasks with no fork group")
      And(s"$noGroupsModule holds B1")
      And("every module's testLogLevel is Debug")
      And("each test writes a line to stdout")
      And("each test writes a line to stderr")
      And("each test sends its working directory as an info message")
      And("each test sends the config map's value for launched as an info message")
      And(s"$serialModule's B1 test fails after it writes its lines")
      When("the test command runs the five modules with four jobs, Mill's ticker on and the framework argument -Dlaunched=yes")
      val launch = workerLaunch
      val result = launch.result

      withClue(result.debugString) {
        shouldRunEachForkGroupInItsOwnWorkers(launch.runs(parallelModule), Some(parallelModule))
      }

      And(s"$parallelModule's A1 and A2 each ran in a run of its own")
      ofForkGroup(launch.runs(parallelModule), 1).map(_.contentNames) should contain theSameElementsAs Seq(Seq("A1"), Seq("A2"))

      And(s"${listed(modulesWithOneRunPerForkGroup)} each have one run per fork group, holding B1 and B2, then A1 and A2")
      withClue(result.debugString) {
        modulesWithOneRunPerForkGroup.foreach { module =>
          launch.runs(module).map(run => (run.forkGroup, run.contentNames.sorted)) should contain theSameElementsAs
            Seq((Some(0), Seq("B1", "B2")), (Some(1), Seq("A1", "A2")))
        }
      }

      And(s"${listed(modulesRunningNoTest)} each have one run, of the first fork group, which ran nothing")
      withClue(result.debugString) {
        modulesRunningNoTest.foreach { module =>
          launch.runs(module).map(run => (run.forkGroup, run.contents)) shouldBe Seq((Some(0), Nil))
        }
      }

      And(s"each event log of ${listed(modulesRunningTests)} is in the processFolder whose sandbox is its worker's working directory")
      withClue(result.debugString) {
        modulesRunningTests.foreach { module =>
          launch.eventLogFolders(module).map(_ / "sandbox") should contain theSameElementsAs launch.workingDirectories(module).distinct
        }
      }

      And(s"${listed(modulesRunningNoTest)} each have one event log, in a processFolder holding a sandbox folder")
      withClue(result.debugString) {
        modulesRunningNoTest.foreach { module =>
          launch.eventLogFolders(module) should have size 1
          os.isDir(launch.eventLogFolders(module).head / "sandbox") shouldBe true
        }
      }

      And(s"each event log of ${listed(modulesUnderTestParallelism)} is in a worker-<i> folder")
      withClue(result.debugString) {
        modulesUnderTestParallelism.foreach(module => launch.eventLogFoldersInWorkerFolders(module) shouldBe launch.eventLogFolders(module))
      }

      And(s"no event log of ${listed(modulesWithoutTestParallelism)} is in a worker-<i> folder")
      withClue(result.debugString) {
        modulesWithoutTestParallelism.foreach(module => launch.eventLogFoldersInWorkerFolders(module) shouldBe empty)
      }

      And("every test received yes as the config map's value for launched")
      modulesRunningTests.foreach(module => launch.launchedValues(module).distinct shouldBe Seq("yes"))

      And("each run's stdout and stderr hold the lines of the suites it ran, and no others")
      for {
        module <- WorkerLaunchRun.modules
        run <- launch.runs(module)
      } {
        run.stdoutLines.filter(_.startsWith("stdout of ")) should contain theSameElementsAs run.contentNames.map(suite => s"stdout of $module $suite")
        run.stderrLines.filter(_.startsWith("stderr of ")) should contain theSameElementsAs run.contentNames.map(suite => s"stderr of $module $suite")
      }

      And("no console line outside the human-readable output holds a line a test wrote")
      result.consoleLinesOutsideHumanReadableOutput.filter(line => Seq("stdout of ", "stderr of ").exists(line.contains)) shouldBe empty

      And("no console line outside the human-readable output holds ScalaTest's end-of-run summary")
      result.consoleLinesOutsideHumanReadableOutput.filter(line => scalaTestEndOfRunSummaryParts.exists(line.contains)) shouldBe empty

      And("no console line outside the human-readable output holds Mill's list of failed tests")
      result.consoleLinesOutsideHumanReadableOutput.filter(_.contains(millFailedTestListPart)) shouldBe empty

      And("no console line holds Running Test Class")
      result.consoleLines.filter(_.contains("Running Test Class")) shouldBe empty

      And("no module holds a failure")
      WorkerLaunchRun.modules.flatMap(launch.failureMessages) shouldBe empty

      And("Mill's testForked and testOnly task folders do not exist")
      launch.millTestTaskFolders shouldBe empty

      And(s"the test command fails with The tests of $serialModule failed")
      shouldFail(result)
      shouldWriteToTheConsole(result, s"The tests of $serialModule failed")
    }
  }

  Feature("A worker that cannot start") {

    Scenario("A worker that cannot start fails the test command, and the other fork groups' runs are kept") {
      withEveryWorkerBuild { build =>
        Given("a module of three fork groups, holding B1 and B2, then A1 alone, then A2 alone, with test parallelism off")
        build.setForkGrouping("""Seq(Seq("samples.B1", "samples.B2"), Seq("samples.A1"), Seq("samples.A2"))""")
        And("B1's test writes a testargs file into the second fork group's processFolder, so Mill cannot start a worker there")
        build.writeSuite(
          "B1",
          """val testargs = java.nio.file.Paths.get("..", "..", "samples.A1", "testargs")
            |    java.nio.file.Files.createDirectories(testargs.getParent)
            |    java.nio.file.Files.write(testargs, Array.emptyByteArray)""".stripMargin
        )
        When("the test command runs the module")
        val (result, json) = build.resultAndJsonOutputOfTestCommand()

        Then("the module node core.test holds exactly one failure, whose message begins Starting worker 0 of fork group 1 failed:")
        val failures = json.node(NodeKind.Module, "core.test").failureMessages
        withClue(result.debugString) {
          failures should have size 1
          failures.head should startWith("Starting worker 0 of fork group 1 failed: ")
        }

        And("the JSON output's root holds no failure")
        withClue(result.debugString) {
          json.failureMessages shouldBe empty
        }

        And("the module's runs are the first fork group's, holding B1 and B2, then the third's, holding A2")
        runs(json).map(run => (run.forkGroup, run.contentNames)) shouldBe Seq((Some(0), Seq("B1", "B2")), (Some(2), Seq("A2")))

        And("the test command fails")
        shouldFail(result)
      }
    }
  }
}
