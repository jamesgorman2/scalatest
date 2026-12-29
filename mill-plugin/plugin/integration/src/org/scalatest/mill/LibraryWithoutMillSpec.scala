package org.scalatest.mill

import compatibility.recorders.FrameworkLauncher
import java.time.Instant
import mill.api.PathRef
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.consolidation.Writer
import org.scalatest.consolidation.testresults.state.BuildTool
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class LibraryWithoutMillSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with FixtureBuilds {

  private val module: ModuleName = ModuleName("core.test")

  private final case class RunOutsideMill(eventLogLines: Seq[String], stdoutLines: Seq[String], stderrLines: Seq[String])

  private def runClasspath(build: FixtureBuild): Seq[os.Path] = {
    val result = build.eval(Seq("show", "core.test.runClasspath"))
    withClue(result.debugString) {
      result.isSuccess shouldBe true
    }
    upickle.default.read[Seq[PathRef]](result.out).map(_.path)
  }

  private def codeSource(loaded: Class[?]): os.Path = os.Path(java.nio.file.Paths.get(loaded.getProtectionDomain.getCodeSource.getLocation.toURI))

  private def runOutsideMill(build: FixtureBuild, suite: String): RunOutsideMill = {
    val runFolder = build.workspace / "outside-mill"
    os.makeDir.all(runFolder)
    val eventLog = runFolder / "event-log.jsonl"
    // The launcher needs the test interface and the Scala library these tests are compiled with.
    val classpath = Seq(
      codeSource(FrameworkLauncher.getClass),
      codeSource(classOf[sbt.testing.Framework]),
      codeSource(classOf[Option[?]])
    ) ++ runClasspath(build)
    val result = os.call(
      cmd = Seq(
        (os.Path(sys.props("java.home")) / "bin" / "java").toString,
        "-cp",
        classpath.mkString(java.io.File.pathSeparator),
        s"-Dcompatibility.suites=$suite",
        s"-Dcompatibility.loggerLines=${runFolder / "logger-lines.txt"}",
        s"-Dcompatibility.events=${runFolder / "events.txt"}",
        s"-Dcompatibility.summary=${runFolder / "summary.txt"}",
        "compatibility.recorders.FrameworkLauncher"
      ) ++ RunnerArgument.forEventLogFile(eventLog.toNIO),
      cwd = runFolder,
      check = false
    )
    withClue(s"${result.out.text()}\n${result.err.text()}") {
      result.exitCode shouldBe 0
    }
    RunOutsideMill(os.read.lines(eventLog), result.out.lines(), result.err.lines())
  }

  private final class RecordingWriter extends Writer {

    private val written = new StringBuilder

    def print(flush: Boolean)(text: String): Unit = written.append(text)

    def println(line: String): Unit = written.append(line).append('\n')

    def flush(): Unit = ()

    def lines: Seq[String] = written.toString.linesIterator.toVector
  }

  private def humanReadableOutputOf(run: RunOutsideMill): Seq[String] = {
    val consolidation = ConsolidatedTestResultStateBuilder.start(BuildTool("Mill", mill.api.BuildInfo.millVersion), () => Instant.now())
    val moduleBuilder = consolidation.module(module)
    moduleBuilder.start()
    val runBuilder = moduleBuilder.addRun(None)
    run.eventLogLines.foreach(line => runBuilder.add(RunEvent.decode(line)))
    run.stdoutLines.foreach(line => runBuilder.add(CapturedIO.Stdout(line)))
    run.stderrLines.foreach(line => runBuilder.add(CapturedIO.Stderr(line)))
    runBuilder.end()
    moduleBuilder.end()
    consolidation.end()
    val output = new RecordingWriter
    HumanReadableWriter(output)(consolidation.state)
    output.lines
  }

  Feature("The library writes the same human-readable output without Mill as under scalatest/test") {

    Scenario("Outside Mill, the library writes the same human-readable output as scalatest/test for the same run", AreaTag.HumanReadable) {
      withFixtureBuild(FixtureName.libraryWithoutMill) { build =>
        Given("scalatest/test, invoked as mill scalatest/test core.test, has run core.test, a module holding CalculatorSuite")
        build.compileTestModules("core.test")
        val evaluation = build.runScalatestTestWithTicker("core.test")
        shouldSucceed(evaluation)
        withClue(evaluation.debugString) {
          evaluation.treeLines should not be empty
        }

        When("CalculatorSuite runs through Framework outside Mill, given the ScalaTest runner argument that turns the emitter on and names the file to which the run writes its test event log")
        val run = runOutsideMill(build, "samples.CalculatorSuite")
        And("the events this fork reads back from that test event log, and the run's stdout and stderr lines, are fed directly to the consolidation library as a run of the module core.test, with colour on")
        val output = humanReadableOutputOf(run)

        Then("the library's human-readable output is scalatest/test's, with the prefix Mill puts on every line scalatest/test's own task writes removed from each line")
        withClue(evaluation.debugString) {
          evaluation.colourMarkedSummaryLine shouldBe defined
          output.map(line => MillCommandResult.withoutResetsBeforeAColour(MillCommandResult.colourMarked(line))) shouldBe
            evaluation.colourMarkedHumanReadableLines.map(MillCommandResult.withoutResetsBeforeAColour)
        }
      }
    }
  }
}
