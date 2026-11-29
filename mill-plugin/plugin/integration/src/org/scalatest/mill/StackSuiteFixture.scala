package org.scalatest.mill

import java.nio.file.Files
import org.scalatest.GivenWhenThen
import org.scalatest.Outcome
import org.scalatest.TestSuite
import org.scalatest.TestSuiteMixin
import org.scalatest.matchers.should

import scala.collection.mutable

trait StackSuiteFixture extends SharedFixtureBuilds with CoreTestCommandStep with TestSuiteMixin { this: TestSuite & GivenWhenThen & should.Matchers =>

  protected val sharedStackSuiteBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.arguments,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.noMarkersFolder)
        .and(
          WorkspaceReset.nothingAt(os.sub / "tests.txt", os.sub / "other.txt", os.sub / "report.json", os.sub / "other.json", os.sub / "reports")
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

    private val pushesMarkerLine: String = """    Files.write(markers.resolve("StackSuite.pushes"), Array.emptyByteArray)"""
  }

  extension (build: FixtureBuild) {

    protected def stackSuite: StackSuiteSample = new StackSuiteSample(build)

    protected def filesWithoutDeletePermission: FilesWithoutDeletePermission = new FilesWithoutDeletePermission(build.workspace)
  }

  protected def givenStackSuite(): Unit = Given("core.test holds StackSuite, an AnyFunSuite whose test pushes succeeds and whose test pops fails")

  protected def thenTheTestCommandShouldFail(result: TestCommandResult, messageDescription: String, messageTexts: String*): Unit = {
    Then(s"Mill should report that the test command failed, with a message $messageDescription")
    shouldFail(result)
    messageTexts.foreach(shouldWriteToTheConsole(result, _))
  }

  protected def andNeitherTestShouldHaveRun(build: FixtureBuild): Unit = {
    And("neither pushes nor pops should have run")
    build.anyTestWorkerStarted shouldBe false
  }

  protected def stdoutShouldHoldNoConsolidatedOutput(keyword: String => Unit, result: TestCommandResult): Unit = {
    keyword("stdout should hold no consolidated output")
    shouldHoldNoConsolidatedOutput(result)
  }

  protected def stdoutShouldHoldTheHumanReadableOutput(keyword: String => Unit, result: TestCommandResult): Unit = {
    keyword("stdout should hold the human-readable output")
    withClue(result.debugString) {
      shouldHoldStackSuitesLines(result.treeLines.map(_.trim))
      result.summaryLine shouldBe defined
    }
  }

  protected def theFileShouldHoldTheHumanReadableOutput(keyword: String => Unit, build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit = {
    keyword(s"the file $file should hold the human-readable output")
    shouldHoldTheHumanReadableOutput(build, file, result)
  }

  protected def shouldHoldTheHumanReadableOutput(build: FixtureBuild, file: os.SubPath, result: TestCommandResult): Unit =
    withClue(result.debugString) {
      val lines = build.humanReadableOutputFile(file).trimmedUncolouredLines
      shouldHoldStackSuitesLines(lines)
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

  private def shouldHoldStackSuitesLines(lines: Seq[String]): Unit =
    lines should contain allOf ("StackSuite:", "- pushes", "- pops *** FAILED ***")
}
