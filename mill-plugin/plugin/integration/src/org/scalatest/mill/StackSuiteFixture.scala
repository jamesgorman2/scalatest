package org.scalatest.mill

import java.nio.file.Files
import org.scalatest.GivenWhenThen
import org.scalatest.Outcome
import org.scalatest.TestSuite
import org.scalatest.TestSuiteMixin
import org.scalatest.matchers.should

import scala.collection.mutable

trait StackSuiteFixture
    extends SharedFixtureBuilds
    with FixtureBuildSteps
    with CoreTestCommandStep
    with HumanReadableOutputSteps
    with TestSuiteMixin { this: TestSuite & GivenWhenThen & should.Matchers =>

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

  private val filesLeftWithoutDeletePermission: mutable.Buffer[os.Path] = mutable.Buffer.empty

  // A file left without delete permission would stop the shared build's reset, and the next run's workspace set-up, from deleting it.
  abstract protected override def withFixture(test: NoArgTest): Outcome =
    try {
      super.withFixture(test)
    } finally {
      filesLeftWithoutDeletePermission.filter(os.exists(_)).foreach(file => Files.setAttribute(file.toNIO, "dos:readonly", false))
      filesLeftWithoutDeletePermission.clear()
    }

  protected final class FilesWithoutDeletePermission(workspace: os.Path) {

    def write(path: os.SubPath, text: String): Unit = {
      val file = workspace / path
      os.write(file, text)
      filesLeftWithoutDeletePermission += file
      Files.setAttribute(file.toNIO, "dos:readonly", true)
    }
  }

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

    val pushesMarker: String = "StackSuite.pushes"

    val popsMarker: String = "StackSuite.pops"

    private val pushesMarkerLine: String = s"""    Files.write(markers.resolve("$pushesMarker"), Array.emptyByteArray)"""
  }

  extension (build: FixtureBuild) {

    protected def stackSuite: StackSuiteSample = new StackSuiteSample(build)

    protected def filesWithoutDeletePermission: FilesWithoutDeletePermission = new FilesWithoutDeletePermission(build.workspace)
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

  protected def stdoutShouldHoldNoConsolidatedOutputThoughPushesRan(keyword: String => Unit, build: FixtureBuild, result: TestCommandResult): Unit = {
    stdoutShouldHoldNoConsolidatedOutput(keyword, result)
    // A test command that failed before any test started would pass the check above.
    shouldHaveRun(build, result, StackSuiteSample.pushesMarker)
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

  protected def theFileShouldHoldTheSameHumanReadableOutputAs(
      keyword: String => Unit,
      build: FixtureBuild,
      file: os.SubPath,
      otherFile: os.SubPath,
      result: TestCommandResult
  ): Unit = {
    keyword(s"the file $file should hold the same human-readable output as the file $otherFile")
    withClue(result.debugString) {
      build.humanReadableOutputFile(file).text shouldBe build.humanReadableOutputFile(otherFile).text
    }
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
