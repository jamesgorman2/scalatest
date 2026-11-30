package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue
import org.scalatest.matchers.should

/**
 * The steps of the output-argument and output-file scenarios, over a build whose core.test holds StackSuite. A step
 * that invokes the test command parses its arguments and writes its output files from one run of StackSuite.
 */
private[mill] trait StackSuiteSteps { this: GivenWhenThen & should.Matchers =>

  protected val workspaceRoot: Path = TestCommandUnderTest.workspaceRoot

  private val lineSeparator: String = "\n"

  private val failedPopsLine: String = "- pops *** FAILED ***"

  protected final class Invocation(arguments: Seq[String]) {

    val parsed: Either[TestCommandFailure, TestCommandArguments] = TestCommandArguments.parse(arguments, workspaceRoot)

    def failure: TestCommandFailure = parsed.left.getOrElse(fail(s"${arguments.mkString(" ")} was accepted"))

    def accepted: TestCommandArguments =
      parsed.fold(failure => fail(s"${arguments.mkString(" ")} was rejected: ${failure.message}"), identity)

    /** The test command runs its tests only where its arguments parse: it takes no other step before parsing them. */
    def runsTests: Boolean = parsed.isRight

    def writesConsolidatedOutputToStdout: Boolean = parsed.exists(_.stdoutCharacters.writesHumanReadableOutput)

    private lazy val writtenFiles: Map[Path, String] = {
      val targets = new RecordingOutputTargets
      val outputFiles = new ConsolidatedOutputFiles(accepted.outputFiles, targets.at, lineSeparator, write => write)
      val consolidation = new ConsolidationUnderTest().consolidation
      StackSuiteSteps.addStackSuiteRun(consolidation)
      consolidation.end()
      consolidation.write(outputFiles.writers)
      targets.written
    }

    def fileText(file: String): String = writtenFiles.getOrElse(workspaceRoot.resolve(file), fail(s"no output was written to $file"))
  }

  protected def givenTheBackground(): Unit = {
    Given("a Mill 1.3.1 build that adds the Mill plugin, at the release of this fork under test, as the entry com.edc::scalatest-mill of its build.mill header's mvnDeps")
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSuite, " +
        "an AnyFunSuite whose test pushes succeeds and whose test pops fails"
    )
    And("each argument of a mill command line reaches mill exactly as written, with no shell expansion")
  }

  protected def whenInvokedWith(arguments: String*): Invocation = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    new Invocation(testCommandArguments)
  }

  protected def theTestCommandShouldFail(keyword: String => Unit, invocation: Invocation, messageDescription: String, messageTexts: String*): Unit = {
    keyword(s"Mill should report that the test command failed, with a message $messageDescription")
    val message = invocation.failure.message
    messageTexts.foreach(text => message should include(text))
  }

  protected def neitherTestShouldHaveRun(keyword: String => Unit, invocation: Invocation): Unit = {
    keyword("neither pushes nor pops should have run")
    invocation.runsTests shouldBe false
  }

  protected def theTestPushesShouldHaveRun(keyword: String => Unit, invocation: Invocation): Unit = {
    keyword("the test pushes should have run")
    invocation.runsTests shouldBe true
  }

  protected def stdoutShouldHoldNoConsolidatedOutput(keyword: String => Unit, invocation: Invocation): Unit = {
    keyword("stdout should hold no consolidated output")
    invocation.writesConsolidatedOutputToStdout shouldBe false
  }

  protected def stdoutShouldHoldTheHumanReadableOutput(keyword: String => Unit, invocation: Invocation): Unit = {
    keyword("stdout should hold the human-readable output")
    invocation.accepted.stdoutCharacters.writesHumanReadableOutput shouldBe true
  }

  protected def theFileShouldHoldTheHumanReadableOutput(keyword: String => Unit, invocation: Invocation, file: String): Unit = {
    keyword(s"the file $file should hold the human-readable output")
    val lines = invocation.fileText(file).split(lineSeparator).toSeq.map(StackSuiteSteps.withoutColour(_).trim)
    lines should contain allOf ("StackSuite:", "- pushes", failedPopsLine)
    lines.lastOption.exists(_.startsWith("Suites: ")) shouldBe true
  }

  protected def theFileShouldHoldTheSameHumanReadableOutputAs(keyword: String => Unit, invocation: Invocation, file: String, otherFile: String): Unit = {
    keyword(s"the file $file should hold the same human-readable output as the file $otherFile")
    invocation.fileText(file) shouldBe invocation.fileText(otherFile)
  }

  protected def theFileShouldHoldJsonOutputHoldingCoreTest(keyword: String => Unit, invocation: Invocation, file: String): Unit = {
    keyword(s"the file $file should hold JSON output whose root holds the module node core.test")
    val root = StackSuiteSteps.fields(JsonReader.read(invocation.fileText(file)))
    root.get("kind") shouldBe Some(JsonValue.Text("root"))
    root.get("contents").toSeq.flatMap(StackSuiteSteps.items).map(StackSuiteSteps.fields(_).get("name")) shouldBe Seq(Some(JsonValue.Text("core.test")))
  }
}

private[mill] object StackSuiteSteps {

  private val colour: String = "\u001b\\[[0-9;]*m"

  private def withoutColour(line: String): String = line.replaceAll(colour, "")

  private def fields(value: JsonValue): Map[String, JsonValue] =
    value match {
      case JsonValue.Object(fields) => fields.toMap
      case other => throw new IllegalArgumentException(s"$other is not a JSON object")
    }

  private def items(value: JsonValue): Seq[JsonValue] =
    value match {
      case JsonValue.Array(items) => items
      case other => throw new IllegalArgumentException(s"$other is not a JSON array")
    }

  /** Adds to the consolidation one run of StackSuite in core.test, in which pushes succeeds and pops fails. */
  private def addStackSuiteRun(consolidation: Consolidation): Unit = {
    val suite = """[{"suiteId":"StackSuite","index":0}]"""
    val pushes = """[{"suiteId":"StackSuite","index":0},{"test":"pushes"}]"""
    val pops = """[{"suiteId":"StackSuite","index":0},{"test":"pops"}]"""
    val eventLog = Seq(
      EventLogs.runStarted,
      s"""{"item":"structure","nodes":[{"id":$suite,"kind":"suite","name":"StackSuite","suiteId":"StackSuite","className":"StackSuite"},""" +
        s"""{"id":$pushes,"kind":"test","parent":$suite,"position":0,"name":"pushes","label":"- pushes"},""" +
        s"""{"id":$pops,"kind":"test","parent":$suite,"position":1,"name":"pops","label":"- pops"}]}""",
      s"""{"item":"event","node":$suite,"executions":[1],"event":"SuiteStarting","threadName":"main","timeStamp":1}""",
      s"""{"item":"event","node":$pushes,"executions":[1,1],"event":"TestStarting","threadName":"main","timeStamp":2}""",
      s"""{"item":"event","node":$pushes,"executions":[1,1],"event":"TestSucceeded","threadName":"main","timeStamp":3}""",
      s"""{"item":"event","node":$pops,"executions":[1,1],"event":"TestStarting","threadName":"main","timeStamp":4}""",
      s"""{"item":"event","node":$pops,"executions":[1,1],"event":"TestFailed","message":"the stack was empty","threadName":"main","timeStamp":5}""",
      s"""{"item":"event","node":$suite,"executions":[1],"event":"SuiteCompleted","threadName":"main","timeStamp":6}""",
      EventLogs.runEndedCompleted
    )
    EventLogs.addRunReading(consolidation, ModuleName("core.test"), eventLog)
  }
}
