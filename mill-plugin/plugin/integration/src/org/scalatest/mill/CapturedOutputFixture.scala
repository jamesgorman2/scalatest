package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

/** The `captured-output` fixture build, whose JVM test module `core.test` holds `AddSuite`. */
private[mill] final class CapturedOutputFixture private (build: FixtureBuild) {

  import CapturedOutputFixture.*

  private var millsTickerArguments: Seq[String] = Nil

  def addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue(): Unit = {
    build.appendToBuild(flakyValue)
    build.addToTestModule("def flakyInput = Task.Input { FlakyValue(\"flaky\") }")
  }

  // The check, before the consolidation starts, evaluates the module's `testArgsDefault`.
  def serializeTheInputFirstBeforeTheConsolidationStarts(): Unit =
    build.addToTestModule("def testArgsDefault = Task { flakyInput(); Seq.empty[String] }")

  // The run evaluation, inside the consolidation, is the only evaluation that reaches the module's `forkEnv`.
  def runTestCommandSerializingTheInputFirstWhileTheConsolidationIsOpenOn(module: String): JsonNode = {
    build.addToTestModule("def forkEnv = Task { super.forkEnv() ++ Map(\"FLAKY\" -> flakyInput().value) }")
    runTestCommandWritingJsonOutputOn(module)._2
  }

  // The check evaluates the module's `testArgsDefault`. The test command cannot run a module whose `testArgsDefault`
  // ScalaTest does not recognise, so it stops before the consolidation starts.
  def checkWritesTheLineThenTheTestCommandStops(line: String): Unit =
    build.addToTestModule(s"def testArgsDefault = Task { println(\"$line\"); Seq(\"--not-a-scalatest-argument\") }")

  def addCompileWarningThatAMatchMayNotBeExhaustive(): Unit =
    os.write(build.workspace / "core" / "test" / "src" / "NonExhaustiveMatch.scala", nonExhaustiveMatch, createFolders = true)

  def addTaskWritingTheLine(task: String, line: String): Unit =
    build.appendToBuild(Seq(s"def $task() = Task.Command {", s"  println(\"$line\")", "}").mkString("\n"))

  def turnOnMillsTicker(): Unit = millsTickerArguments = Seq("--ticker", "true")

  // Mill writes its warning naming an input on the thread that evaluates the input. With one job, that thread is the
  // test command's own.
  def runTestCommandOn(module: String): TestCommandResult =
    build.runTestCommandWithMillArguments(FixtureBuild.jobsArguments(1) ++ millsTickerArguments)(module, "-fJ", build.jsonOutputFile.toString)

  def runTestCommandWritingJsonOutputOn(module: String): (TestCommandResult, JsonNode) = build.resultAndJsonOutput(runTestCommandOn(module))

  def runOnTheSameCommandLineAsTheTestCommandOn(task: String, module: String): TestCommandResult =
    build.runTestCommandWithMillArguments(millsTickerArguments ++ Seq(task, "+"))(module)
}

private[mill] object CapturedOutputFixture {

  def apply(build: FixtureBuild): CapturedOutputFixture = {
    build.addSuites("AddSuite")
    new CapturedOutputFixture(build)
  }

  private val flakyValue: String = Seq(
    "final case class FlakyValue(value: String)",
    "",
    "object FlakyValue {",
    "  private val serializations = new java.util.concurrent.atomic.AtomicInteger(0)",
    "",
    "  given flakyValueReadWriter: upickle.ReadWriter[FlakyValue] = upickle.readwriter[String].bimap[FlakyValue](",
    "    flaky => {",
    "      if (serializations.getAndIncrement() == 0) throw new IllegalStateException(\"not yet serializable\")",
    "      flaky.value",
    "    },",
    "    FlakyValue(_)",
    "  )",
    "}"
  ).mkString("\n")

  private val nonExhaustiveMatch: String =
    Seq(
      "object NonExhaustiveMatch {",
      "  def first(value: Option[Int]): Int = value match {",
      "    case Some(number) => number",
      "  }",
      "}"
    ).mkString("\n")
}

/**
 * Gives each scenario of a suite the one `captured-output` build that the suite's scenarios share, reset to the
 * fixture's build file and `core.test` sources with no JSON output.
 */
private[mill] trait CapturedOutputBuilds extends SharedFixtureBuilds { this: Suite & should.Matchers =>

  private val sharedCapturedOutputBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.capturedOutput, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src").and(WorkspaceReset.noJsonOutputFile))(_ => ())

  protected def withCapturedOutputFixture[A](test: CapturedOutputFixture => A): A =
    sharedCapturedOutputBuild.use(build => test(CapturedOutputFixture(build)))
}
