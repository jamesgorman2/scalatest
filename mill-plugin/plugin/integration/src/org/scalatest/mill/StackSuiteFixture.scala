package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.TestSuite
import org.scalatest.matchers.should

trait StackSuiteFixture
    extends SharedFixtureBuilds
    with FixtureBuildSteps
    with CoreTestCommandStep
    with HumanReadableOutputSteps { this: TestSuite & GivenWhenThen & should.Matchers =>

  protected val sharedStackSuiteBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.arguments,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.noMarkersFolder)
        .and(
          WorkspaceReset.nothingAt(HumanReadableOutputFile.testsTxt, os.sub / "other.txt", os.sub / "report.json", os.sub / "other.json", os.sub / "reports")
        )
    )(addStackSuite)

  protected def withStackSuiteBuild[A](test: FixtureBuild => A): A =
    withFixtureBuild(FixtureName.arguments) { build =>
      addStackSuite(build)
      test(build)
    }

  private def addStackSuite(build: FixtureBuild): Unit = build.addSuites("StackSuite")

  protected final class StackSuiteSample(build: FixtureBuild) {

    def recordWhetherAFileExistsWhenPushesStarts(file: os.SubPath): Unit = {
      val recordingLines = Seq(
        StackSuiteSample.pushesMarkerLine,
        s"""    val recordedFile = Paths.get(sys.env("MILL_WORKSPACE_ROOT"), "$file")""",
        s"""    val recordedFileState = if (Files.exists(recordedFile)) "a file existed at $file" else "${StackSuiteSample.noFileExistedAt(file)}"""",
        """    Files.write(markers.resolve(recordedFileState), Array.emptyByteArray)"""
      )
      build.replaceInSample("StackSuite.scala", StackSuiteSample.pushesMarkerLine, recordingLines.mkString("\n"))
    }
  }

  protected object StackSuiteSample {

    def noFileExistedAt(file: os.SubPath): String = s"no file existed at $file"

    val pushesMarker: TestMarker = TestMarker("StackSuite", "pushes")

    val popsMarker: TestMarker = TestMarker("StackSuite", "pops")

    private val pushesMarkerLine: String = s"""    Files.write(markers.resolve("${pushesMarker.fileName}"), Array.emptyByteArray)"""
  }

  extension (build: FixtureBuild) {

    protected def stackSuite: StackSuiteSample = new StackSuiteSample(build)
  }

  protected def givenTheBackground(): Unit = {
    givenABuildThatAddsTheMillPlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSuite, " +
        "an AnyFunSuite whose test pushes succeeds and whose test pops fails"
    )
    andEachArgumentReachesMillAsWritten()
  }

  protected def theTestCommandShouldFail(keyword: String => Unit, result: TestCommandResult, messageDescription: String, messageTexts: String*): Unit = {
    keyword(s"Mill should report that the test command failed, with a message $messageDescription")
    shouldFail(result)
    messageTexts.foreach(shouldWriteToTheConsole(result, _))
  }

  protected def neitherTestShouldHaveRun(keyword: String => Unit, build: FixtureBuild): Unit = {
    keyword("neither pushes nor pops should have run")
    Seq(StackSuiteSample.pushesMarker, StackSuiteSample.popsMarker).filter(build.hasMarker) shouldBe empty
  }

  protected def placeShouldHoldTheHumanReadableOutput(
      keyword: String => Unit,
      place: HumanReadableOutputPlace,
      build: FixtureBuild,
      result: TestCommandResult
  ): Unit = {
    keyword(s"${place.name} should hold the human-readable output")
    shouldHoldTheHumanReadableOutput(place, build, result)
  }

  protected def shouldHoldTheHumanReadableOutput(place: HumanReadableOutputPlace, build: FixtureBuild, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      val lines = place.trimmedUncolouredLines(build, result)
      lines should contain allOf ("StackSuite:", "- pushes", failedPopsLine)
      lines.lastOption.exists(_.startsWith("Suites: ")) shouldBe true
    }

  protected def theFileShouldHoldJsonOutputHoldingCoreTest(keyword: String => Unit, build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit = {
    keyword(s"the file $file should hold JSON output whose root holds the module node core.test")
    withClue(result.debugString) {
      val json = JsonNode.read(build.workspace / file)
      json.kind shouldBe NodeKind.Root
      json.contentNames shouldBe Seq("core.test")
    }
  }
}
