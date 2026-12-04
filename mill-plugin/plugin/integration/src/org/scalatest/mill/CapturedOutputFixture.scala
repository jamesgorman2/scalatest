package org.scalatest.mill

/** The `captured-output` fixture build, whose JVM test module `core.test` holds `AddSuite`. */
private[mill] final class CapturedOutputFixture private (build: FixtureBuild) {

  import CapturedOutputFixture.*

  def addInputThatMillWarnsAboutTheFirstTimeItSerializesTheValue(): Unit = {
    build.appendToBuild(flakyValue)
    build.addToTestModule("def flakyInput = Task.Input { FlakyValue(\"flaky\") }")
  }

  // The run evaluation, inside the consolidation, is the only evaluation that reaches the module's `forkEnv`.
  def serializeTheInputFirstWhileTheConsolidationIsOpen(): Unit =
    build.addToTestModule("def forkEnv = Task { super.forkEnv() ++ Map(\"FLAKY\" -> flakyInput().value) }")

  // The check, before the consolidation starts, evaluates the module's `testArgsDefault`.
  def serializeTheInputFirstBeforeTheConsolidationStarts(): Unit =
    build.addToTestModule("def testArgsDefault = Task { flakyInput(); Seq.empty[String] }")

  // The check evaluates the module's `testArgsDefault`. The test command cannot run a module whose `testArgsDefault`
  // ScalaTest does not recognise, so it stops before the consolidation starts.
  def checkWritesTheLineThenTheTestCommandStops(line: String): Unit =
    build.addToTestModule(s"def testArgsDefault = Task { println(\"$line\"); Seq(\"--not-a-scalatest-argument\") }")

  def addModuleWhoseCompileWarnsThatAMatchMayNotBeExhaustive(module: String): Unit = {
    build.addScalaModule(module)
    os.write(build.workspace / module / "src" / "Lib.scala", nonExhaustiveMatch(module), createFolders = true)
  }

  def testModuleDependsOn(module: String): Unit = build.addToTestModule(s"def moduleDeps = super.moduleDeps ++ Seq($module)")

  // Mill writes its warning naming an input on the thread that evaluates the input. With one job, that thread is the
  // test command's own.
  def runTestCommandOn(module: String): TestCommandResult =
    build.runTestCommandWithMillArguments(FixtureBuild.jobsArguments(1))(module, "-fJ", build.jsonOutputFile.toString)

  def runTestCommandWritingJsonOutputOn(module: String): (TestCommandResult, JsonNode) = build.resultAndJsonOutput(runTestCommandOn(module))

  /** Runs the build's task `task` and then the test command on `module`, in one `mill` command, with Mill's ticker on. */
  def runTaskThenTheTestCommandOn(task: String, module: String): TestCommandResult =
    build.runTestCommandWithMillArguments(Seq("--ticker", "true", task, "+"))(module)
}

private[mill] object CapturedOutputFixture {

  def apply(build: FixtureBuild): CapturedOutputFixture = {
    build.addSuites("AddSuite")
    new CapturedOutputFixture(build)
  }

  /** The fixture, with `core.test` compiled, so that no compiler output is captured against it. */
  def compiled(build: FixtureBuild): CapturedOutputFixture = {
    val fixture = apply(build)
    build.compileTestModules("core.test")
    fixture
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

  private def nonExhaustiveMatch(module: String): String =
    Seq(
      s"package $module",
      "",
      "object Lib {",
      "  def first(value: Option[Int]): Int = value match {",
      "    case Some(number) => number",
      "  }",
      "}"
    ).mkString("\n")
}
