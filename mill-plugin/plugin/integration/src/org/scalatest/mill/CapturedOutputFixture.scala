package org.scalatest.mill

import org.scalatest.Suite
import org.scalatest.matchers.should

/** The `captured-output` fixture build, whose JVM test module `core.test` holds `AddSuite`. */
private[mill] final class CapturedOutputFixture private (build: FixtureBuild) {

  import CapturedOutputFixture.*

  private var millsTickerArguments: Seq[String] = Nil

  private var moduleWithTheConsolidationOpen: Option[String] = None

  def addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue(): Unit = {
    build.appendToBuild(flakyValue)
    build.addToTestModule("def flakyInput = Task.Input { FlakyValue(\"flaky\") }")
  }

  // The check evaluates the module's `testArgsDefault` before the consolidation starts.
  def serializeTheInputFirstBeforeTheConsolidationStarts(): Unit =
    build.addToTestModule("def testArgsDefault = Task { flakyInput(); Seq.empty[String] }")

  def openTheConsolidationOn(module: String): Unit = moduleWithTheConsolidationOpen = Some(module)

  // Only the run evaluation, which runs while the consolidation is open, reaches the module's `forkEnv`.
  def serializeTheInputFirst(): JsonNode = {
    val module = moduleWithTheConsolidationOpen.getOrElse(throw new IllegalStateException("The consolidation is not open in any module"))
    build.addToTestModule("def forkEnv = Task { super.forkEnv() ++ Map(\"FLAKY\" -> flakyInput().value) }")
    runScalatestTestWritingJsonOutputOn(module)._2
  }

  // The check evaluates the module's `testArgsDefault`. ScalaTest does not recognise `--not-a-scalatest-argument`, so
  // `scalatest/test` cannot run the module and stops before the consolidation starts.
  def checkWritesTheLineThenScalatestTestStops(line: String): Unit =
    build.addToTestModule(s"def testArgsDefault = Task { println(\"$line\"); Seq(\"--not-a-scalatest-argument\") }")

  def addCompileWarningThatAMatchMayNotBeExhaustive(): Unit =
    os.write(build.workspace / "core" / "test" / "src" / "NonExhaustiveMatch.scala", nonExhaustiveMatch, createFolders = true)

  def addTaskWritingTheLine(task: String, line: String): Unit =
    build.appendToBuild(Seq(s"def $task() = Task.Command {", s"  println(\"$line\")", "}").mkString("\n"))

  def turnOnMillsTicker(): Unit = millsTickerArguments = Seq("--ticker", "true")

  // Mill writes its warning naming an input on the thread that evaluates the input. With one job, that thread is
  // `scalatest/test`'s own.
  def runScalatestTestOn(module: String): MillCommandResult =
    build.runScalatestTestWithMillArguments(FixtureBuild.jobsArguments(1) ++ millsTickerArguments)(module, "-fJ", build.jsonOutputFile.toString)

  def runScalatestTestWritingJsonOutputOn(module: String): (MillCommandResult, JsonNode) = build.resultAndJsonOutput(runScalatestTestOn(module))

  def runOnTheSameCommandLineAsScalatestTestOn(task: String, module: String): MillCommandResult =
    build.runScalatestTestWithMillArguments(millsTickerArguments ++ Seq(task, "+"))(module)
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
 * Gives each scenario of a suite the suite's shared `captured-output` build. Before each scenario, the build file and
 * `core.test` sources are reset to the fixture's, and the JSON output file is removed.
 */
private[mill] trait CapturedOutputBuilds extends SharedFixtureBuilds { this: Suite & should.Matchers =>

  private val sharedCapturedOutputBuild: SharedFixtureBuild =
    sharedFixtureBuild(FixtureName.capturedOutput, WorkspaceReset.fixtureFiles(os.sub / "core" / "test" / "src").and(WorkspaceReset.noJsonOutputFile))(_ => ())

  protected def withCapturedOutputFixture[A](test: CapturedOutputFixture => A): A =
    sharedCapturedOutputBuild.use(build => test(CapturedOutputFixture(build)))
}
