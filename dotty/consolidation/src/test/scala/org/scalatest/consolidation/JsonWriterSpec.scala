package org.scalatest.consolidation

import org.scalactic.source.Position
import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.events.TestEvent
import org.scalatest.events.DecodedStackDepth
import org.scalatest.events.DecodedStackFrame
import org.scalatest.events.DecodedThrowable
import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue
import org.scalatest.events.LineInFile
import org.scalatest.events.RunOutcome
import org.scalatest.events.SeeStackDepthException
import org.scalatest.events.Summary
import org.scalatest.events.TestClassName
import org.scalatest.events.TopOfClass
import org.scalatest.events.TopOfMethod
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class JsonWriterSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private def chunksWrittenForRootFailure(message: String): Vector[String] = {
    val chunks = new JsonChunks
    consolidationOf(attachments = Attachments.none.withFailure(message)).writeTo(JsonWriter(chunks))
    chunks.all
  }

  private def jsonOutputOfEndedState(modules: BuiltModule*): JsonOutputRoot = jsonOutputOf(endedStateOf(modules*))

  private def schemaValidRunNodeOf(run: BuiltRun): JsonValue = jsonOutputOfEndedState(builtModule(Vector(run))).schemaValidModule(module)("contents").only

  private def moduleNodeOf(module: BuiltModule): JsonValue = jsonOutputOf(consolidationOf(Vector(module))).module

  // A run's messages that belong to no node are fed as its first events.
  private def runNodeHolding(messages: TestEvent.Message*): JsonValue = runNodeOf(builtRun(starting = messages))

  "A consolidation" when {

    "written with no JSON writer" should {
      "write the same human-readable output as one written with a JSON writer" in {
        val state = stateOfRuns(sqrtPropSpecRun)
        val withoutJson = linesWrittenFrom(state)(_.coloured)
        val withJson = new HumanReadableLines
        state.writeTo(new RecordingJsonWriter, withJson.coloured)
        withoutJson.lines shouldBe withJson.lines
      }
    }
  }

  "The JSON writer" when {

    "the JSON text is longer than one chunk" should {
      "write it in chunks that join to the whole text" in {
        val message = "😀" * 10000
        val chunks = chunksWrittenForRootFailure(message)
        chunks.size should be > 1
        JsonReader.read(chunks.mkString)("failures").only("message") shouldBe text(message)
      }
    }

    "given an output filter" should {
      "write the JSON output with it" in {
        val json = new RecordingJsonWriter(Set(OutputFilter.MarkupMessages))
        consolidationOf().writeTo(json)
        json.root("filteringCharacters") shouldBe arrayOf(text("m"))
      }
    }
  }

  "The JSON output's root" when {

    "given a build tool, module selectors, an output filter, a failure, output and times" should {
      "contain its module selectors, and its keys in a fixed order" in {
        val root = jsonOutputWith(OutputFilter.IgnoredTests)(
          consolidationOf(
            modules = Vector.empty,
            attachments = Attachments.none.withOutput(CapturedIO.Stderr("discovering\n")).withFailure("discovery failed"),
            moduleSelectors = Vector(ModuleSelector("__.test", Vector(ModuleName("app.test"), module)), moduleSelectedAsItself),
            startedAt = 1000L,
            endedAt = Some(1600L)
          )
        ).root
        root.keys shouldBe
          Vector("kind", "scalaTestVersion", "buildTool", "moduleSelectors", "filteringCharacters", "failed", "outcome", "failures", "startedAt", "endedAt", "duration", "contents", "output")
        root("moduleSelectors") shouldBe arrayOf(
          objectOf("selector" -> text("__.test"), "modules" -> arrayOf(text("app.test"), text("core.test"))),
          objectOf("selector" -> text("core.test"), "modules" -> arrayOf(text("core.test")))
        )
      }
    }

    "written from a root with only its start time" should {
      "have no end time or duration" in {
        val root = jsonOutputOf(consolidationOf(modules = Vector.empty, startedAt = 1000L)).root
        root("startedAt") shouldBe integer(1000L)
        root.keys should contain noneOf ("endedAt", "duration")
      }
    }

    "given no module selector" should {
      "contain an empty list of them" in {
        jsonOutputOf(consolidationOf()).root("moduleSelectors") shouldBe arrayOf()
      }
    }

    "given no failure and no output" should {
      "have no outcome, failures or output" in {
        jsonOutputOf(consolidationOf()).root.keys should contain noneOf ("outcome", "failures", "output")
      }
    }

    "given no failure or output, though a module was given both" should {
      "have no outcome, failures or output" in {
        val moduleAttachments = Attachments.none
          .withFailure("the module's tests did not start")
          .withOutput(CapturedIO.Stdout("loading samples.Noisy\n"))
        val json = jsonOutputOfEndedState(builtModule(runs = Vector.empty, attachments = moduleAttachments))
        json.schemaValidRoot.keys should contain noneOf ("outcome", "failures", "output")
      }
    }

    "given failures and output, interleaved" should {
      "contain each in the order it was attached" in {
        val attachments = Attachments.none
          .withFailure("first failure")
          .withOutput(CapturedIO.Stderr("warn: slow discovery\n"))
          .withOutput(CapturedIO.Stdout("discovering tests\r\n"))
          .withFailure("second failure")
        val root = jsonOutputOf(consolidationOf(attachments = attachments)).root
        root("failures") shouldBe arrayOf(objectOf("message" -> text("first failure")), objectOf("message" -> text("second failure")))
        root("output") shouldBe arrayOf(
          objectOf("kind" -> text("stdio"), "stream" -> text("stderr"), "text" -> text("warn: slow discovery\n")),
          objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("discovering tests\r\n"))
        )
      }
    }

    "given a failure" should {
      "show the root as failed" in {
        jsonOutputOf(consolidationOf(attachments = Attachments.none.withFailure("discovery failed"))).root("failed") shouldBe bool(true)
      }
    }

    "given no failure, and containing a module that has not failed" should {
      "show the root as not failed" in {
        jsonOutputOf(consolidationOf()).root("failed") shouldBe bool(false)
      }
    }
  }

  private def startedAndEnded(module: BuiltModule): BuiltModule = module.copy(startedAt = Some(2000L), endedAt = Some(2750L))

  "A module of the JSON output" when {

    "started and ended" should {
      "contain its times and its duration, then its run nodes" in {
        val moduleNode = moduleNodeOf(startedAndEnded(builtModule()))
        moduleNode.keys shouldBe Vector("kind", "name", "failed", "startedAt", "endedAt", "duration", "contents")
        moduleNode("kind") shouldBe text("module")
        moduleNode("name") shouldBe text("core.test")
        moduleNode("startedAt") shouldBe integer(2000L)
        moduleNode("endedAt") shouldBe integer(2750L)
        moduleNode("duration") shouldBe integer(750L)
      }
    }

    "ended without being started" should {
      "contain only its end time, with no duration" in {
        moduleNodeOf(builtModule(endedAt = Some(2750L))).keys shouldBe Vector("kind", "name", "failed", "endedAt", "contents")
      }
    }

    "started and ended with no run" should {
      "be written with no run node" in {
        moduleNodeOf(startedAndEnded(builtModule(runs = Vector.empty)))("contents") shouldBe arrayOf()
      }
    }

    "given failures and output, interleaved, with its times and a run" should {
      "contain its outcome, failures, times, run node and output in that order, with failures and lines in the order attached" in {
        val attachments = Attachments.none
          .withFailure("first failure")
          .withOutput(CapturedIO.Stdout("loading samples.Noisy\n"))
          .withOutput(CapturedIO.Stderr("warn: slow discovery\r\n"))
          .withFailure("Worker 1 of fork group 1 ended before its run started\nUnrecognized option: -Xsmall")
        val json = jsonOutputOfEndedState(startedAndEnded(builtModule(attachments = attachments)))
        json.schemaValidModule(module) shouldBe objectOf(
          "kind" -> text("module"),
          "name" -> text("core.test"),
          "failed" -> bool(true),
          "outcome" -> text("aborted"),
          "failures" -> arrayOf(
            objectOf("message" -> text("first failure")),
            objectOf("message" -> text("Worker 1 of fork group 1 ended before its run started\nUnrecognized option: -Xsmall"))
          ),
          "startedAt" -> integer(2000L),
          "endedAt" -> integer(2750L),
          "duration" -> integer(750L),
          "contents" -> arrayOf(objectOf("kind" -> text("run"), "number" -> integer(1L), "failed" -> bool(false), "contents" -> arrayOf())),
          "output" -> arrayOf(
            objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("loading samples.Noisy\n")),
            objectOf("kind" -> text("stdio"), "stream" -> text("stderr"), "text" -> text("warn: slow discovery\r\n"))
          )
        )
      }
    }

    "given only output, and ended before the consolidation" should {
      "contain its end time and output, with no outcome and no failures" in {
        val json = jsonOutputOfEndedState(builtModule(runs = Vector.empty, attachments = Attachments.none.withOutput(CapturedIO.Stdout("loading samples.Noisy\n"))))
        json.schemaValidModule(module).keys shouldBe Vector("kind", "name", "failed", "endedAt", "contents", "output")
      }
    }

    "no tests matched in it, and given output" should {
      "have the outcome noTestsMatched, its end time and its output, with no run node" in {
        val clock = clockAt(1000L)
        val consolidation = started(clock)
        val unmatched = consolidation.module(module)
        unmatched.add(stdout("loading samples.Noisy\n"))
        unmatched.noTestsMatched()
        clock.setTo(2750L)
        unmatched.end()
        consolidation.end()
        jsonOutputOf(consolidation.state).schemaValidModule(module) shouldBe objectOf(
          "kind" -> text("module"),
          "name" -> text("core.test"),
          "failed" -> bool(false),
          "outcome" -> text("noTestsMatched"),
          "endedAt" -> integer(2750L),
          "contents" -> arrayOf(),
          "output" -> arrayOf(objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("loading samples.Noisy\n")))
        )
      }
    }

    "no tests matched in it, and it was started and has a run" should {
      "have the outcome noTestsMatched, its start time and its run node" in {
        val consolidation = started(clockAt(1000L))
        val unmatched = consolidation.module(module)
        unmatched.start()
        consolidation.addRun(module)(_.addAll(runOfSuites("Alpha" -> Vector.empty)*))
        unmatched.noTestsMatched()
        unmatched.end()
        consolidation.end()
        val json = jsonOutputOf(consolidation.state).schemaValidModule(module)
        (json("outcome"), json("failed"), json("startedAt")) shouldBe ((text("noTestsMatched"), bool(false), integer(1000L)))
        json("contents").only("contents").only("name") shouldBe text("Alpha")
      }
    }

    "not started because of a failure elsewhere" should {
      "have the outcome notRun, the reason haltOnFailure and an end time, but no start time or duration" in {
        val clock = clockAt(1000L)
        val consolidation = started(clock)
        clock.setTo(2750L)
        consolidation.module(module).endAsNotRun()
        consolidation.end()
        jsonOutputOf(consolidation.state).schemaValidModule(module) shouldBe objectOf(
          "kind" -> text("module"),
          "name" -> text("core.test"),
          "failed" -> bool(false),
          "outcome" -> text("notRun"),
          "reason" -> text("haltOnFailure"),
          "endedAt" -> integer(2750L),
          "contents" -> arrayOf()
        )
      }
    }

    "given a run and a test class that did not run" should {
      "list the test class after the run, as a suite with the outcome notRun" in {
        val consolidation = started()
        val halted = consolidation.module(module)
        halted.start()
        halted.addTestClasses(Vector(TestClassName("samples.QueueSuite")))
        consolidation.addRun(module)(_.addAll(runOfSuites("Alpha" -> Vector.empty)*))
        halted.workersEnded(halted = true)
        halted.end()
        consolidation.end()
        val contents = jsonOutputOf(consolidation.state).schemaValidModule(module)("contents").items
        contents.map(_("kind")) shouldBe Vector(text("run"), text("suite"))
        contents.last shouldBe objectOf(
          "kind" -> text("suite"),
          "name" -> text("samples.QueueSuite"),
          "suiteId" -> text("samples.QueueSuite"),
          "location" -> objectOf("className" -> text("samples.QueueSuite")),
          "failed" -> bool(false),
          "outcome" -> text("notRun"),
          "reason" -> text("haltOnFailure"),
          "contents" -> arrayOf()
        )
      }
    }

    "given a failure but no run" should {
      "be written with no run node, aborted with that failure" in {
        val json = jsonOutputOfEndedState(builtModule(runs = Vector.empty, attachments = Attachments.none.withFailure("core.test.compile failed")))
        val broken = json.schemaValidModule(module)
        (broken("contents"), broken("outcome"), broken("failures")) shouldBe
          ((arrayOf(), text("aborted"), arrayOf(objectOf("message" -> text("core.test.compile failed")))))
      }
    }

    "given a failure but no run, and another module given no failure" should {
      "give the other module no outcome, failures or output" in {
        val brokenModule = builtModule(
          runs = Vector.empty,
          name = ModuleName("broken.test"),
          attachments = Attachments.none.withFailure("broken.test.compile failed")
        )
        val json = jsonOutputOfEndedState(brokenModule, builtModule())
        json.schemaValidModule(module).keys should contain noneOf ("outcome", "failures", "output")
      }
    }

    "given no failure, and containing a run that has not failed" should {
      "show the module as not failed" in {
        moduleNodeOf(builtModule())("failed") shouldBe bool(false)
      }
    }
  }

  "The ScalaTest version the library gives" should {
    "be the one the JSON output's root writes as its scalaTestVersion" in {
      jsonOutputOfEndedState(builtModule()).schemaValidRoot("scalaTestVersion") shouldBe text(ConsolidatedTestResultState.scalaTestVersion)
    }
  }

  private val summary: Summary = Summary(1, 2, 3, 4, 5, 6, 7, 8)

  "A run node of the JSON output" when {

    "its run reported every run-level event and a captured line" should {
      "contain its values in a fixed order" in {
        val run = builtRun(
          starting = Vector(
            TestEvent.RunStarting(3, Map("zone" -> "UTC", "greeting" -> "hello"), None, "main", 100L),
            TestEvent.DiscoveryStarting("main", 110L),
            TestEvent.DiscoveryCompleted(Some(15L), "main", 125L)
          ),
          output = Vector(stdout("dividing\n")),
          closing = Vector(TestEvent.RunAborted("boom", None, Some(400L), Some(summary), None, "main", 500L)),
          ending = Some(RunOutcome.Aborted)
        )
        runNodeOf(run) shouldBe objectOf(
          "kind" -> text("run"),
          "number" -> integer(1L),
          "testCount" -> integer(3L),
          "configMap" -> objectOf("greeting" -> text("hello"), "zone" -> text("UTC")),
          "discovery" -> objectOf("startedAt" -> integer(110L), "duration" -> integer(15L)),
          "failed" -> bool(true),
          "outcome" -> text("aborted"),
          "message" -> text("boom"),
          "startedAt" -> integer(100L),
          "endedAt" -> integer(500L),
          "duration" -> integer(400L),
          "summary" -> objectOf(
            "testsSucceededCount" -> integer(1L),
            "testsFailedCount" -> integer(2L),
            "testsIgnoredCount" -> integer(3L),
            "testsPendingCount" -> integer(4L),
            "testsCanceledCount" -> integer(5L),
            "suitesCompletedCount" -> integer(6L),
            "suitesAbortedCount" -> integer(7L),
            "scopesPendingCount" -> integer(8L)
          ),
          "contents" -> arrayOf(),
          "output" -> arrayOf(objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("dividing\n")))
        )
      }
    }

    "its RunStarting expects no tests" should {
      "have no test count" in {
        runNodeOf(builtRun(starting = Vector(TestEvent.RunStarting(0, Map.empty, None, "main", 100L)))).keys should not contain "testCount"
      }
    }

    "its run reported no run-level event" should {
      "contain only its kind, number, failed value and contents" in {
        runNodeOf(builtRun()) shouldBe objectOf("kind" -> text("run"), "number" -> integer(1L), "failed" -> bool(false), "contents" -> arrayOf())
      }
    }

    "its worker ended without writing its result, though its runEnded event recorded it as completed" should {
      "contain the reason processFailed" in {
        runNodeOf(builtRun(ending = Some(RunOutcome.Completed), workerWroteResult = Some(false)))("reason") shouldBe text("processFailed")
      }
    }

    "its run has the outcome aborted, but its event stream does not contain a RunAborted" should {
      "have no message" in {
        runNodeOf(runEndedAborted).keys should not contain "message"
      }
    }

    "given lines captured from its processes" should {
      "contain them in the order of the run, each with its terminator" in {
        val runNode = runNodeOf(builtRun(output = Vector(stdout("before\n"), stderr("after\r\n"), stdout("unterminated"))))
        runNode("output") shouldBe arrayOf(
          objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("before\n")),
          objectOf("kind" -> text("stdio"), "stream" -> text("stderr"), "text" -> text("after\r\n")),
          objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("unterminated"))
        )
      }
    }

    "given failures, having completed" should {
      "be aborted, and contain them in the order attached, after its outcome" in {
        val failures = Vector("Could not read the event log of worker 0 of fork group 1", "Could not run worker 0 of fork group 1:\nclaim log unreadable")
        schemaValidRunNodeOf(builtRun(failures = failures)) shouldBe objectOf(
          "kind" -> text("run"),
          "number" -> integer(1L),
          "failed" -> bool(true),
          "outcome" -> text("aborted"),
          "failures" -> arrayOf(
            objectOf("message" -> text("Could not read the event log of worker 0 of fork group 1")),
            objectOf("message" -> text("Could not run worker 0 of fork group 1:\nclaim log unreadable"))
          ),
          "contents" -> arrayOf()
        )
      }
    }

    "given a failure, having aborted with a message" should {
      "contain the failure before its message" in {
        val abort = runEventWritten("""RunAborted(message: "out of memory")""")
        val runNode = schemaValidRunNodeOf(builtRun(closing = Vector(abort), ending = Some(RunOutcome.Aborted), failures = Vector("claim log unreadable")))
        runNode.keys.filter(Set("failed", "outcome", "reason", "failures", "message")) shouldBe Vector("failed", "outcome", "failures", "message")
        runNode("failures") shouldBe arrayOf(objectOf("message" -> text("claim log unreadable")))
        runNode("message") shouldBe text("out of memory")
      }
    }

    "given a failure, its worker having written no result" should {
      "contain the reason processFailed, then the failure" in {
        val runNode = schemaValidRunNodeOf(builtRun(workerWroteResult = Some(false), failures = Vector("claim log unreadable")))
        runNode.keys.dropWhile(_ != "reason").take(2) shouldBe Vector("reason", "failures")
        runNode("reason") shouldBe text("processFailed")
        runNode("failures") shouldBe arrayOf(objectOf("message" -> text("claim log unreadable")))
      }
    }

    "given no captured line" should {
      "have no output" in {
        runNodeOf(builtRun()).keys should not contain "output"
      }
    }
  }

  private def nodeOfRowSuiteHolding(kind: NodeKind, name: String)(children: BuiltNode*): JsonValue =
    jsonOutputOfRunHolding(suiteNode("RowSuite")(children*)).node(kind, name)

  private def addsOfRowSuite(addsExecution: BuiltExecution): JsonValue = nodeOfRowSuiteHolding(NodeKind.Test, "adds")(testNode("adds", addsExecution))

  private def rowSuiteNode(rowSuite: BuiltNode.Suite): JsonValue = jsonOutputOfRunHolding(rowSuite).node(NodeKind.Suite, "RowSuite")

  private def queueScopeOfRowSuite(queueExecution: BuiltExecution)(children: BuiltNode*): JsonValue =
    nodeOfRowSuiteHolding(NodeKind.Scope, "A Queue")(scopeNode("A Queue", queueExecution)(children*))

  "A test node in the JSON output" when {

    "it started and succeeded" should {
      "contain its values in a fixed order" in {
        val adds = addsOfRowSuite(
          BuiltExecution.succeeded
            .openedAt(100L, Some(LineInFile(7, "RowSuite.scala", Some("/build/RowSuite.scala"))), threadName = "pool-1")
            .closedAt(110L, durationMillis = Some(8L), threadName = "pool-2")
        )
        adds shouldBe objectOf(
          "kind" -> text("test"),
          "name" -> text("adds"),
          "label" -> text("- adds"),
          "location" -> objectOf("filePath" -> text("/build/RowSuite.scala"), "lineNumber" -> integer(7L)),
          "failed" -> bool(false),
          "outcome" -> text("succeeded"),
          "startedAt" -> integer(100L),
          "endedAt" -> integer(110L),
          "duration" -> integer(8L),
          "threadName" -> text("pool-1"),
          "contents" -> arrayOf()
        )
      }
    }

    "it failed" should {
      "contain its values in a fixed order, its outcome before its message" in {
        val adds = addsOfRowSuite(
          endedByFailure("""TestFailed(message: "2 did not equal 3")""")
            .openedAt(100L, Some(LineInFile(7, "RowSuite.scala", None)), threadName = "pool-1")
            .closedAt(110L, durationMillis = Some(8L))
        )
        adds.keys shouldBe Vector("kind", "name", "label", "location", "failed", "outcome", "message", "startedAt", "endedAt", "duration", "threadName", "contents")
      }
    }

    "it never started in a suite that aborted" should {
      "contain its values in a fixed order, its outcome before its reason" in {
        val abortedRowSuite = suiteNode("RowSuite", endedByFailure("""SuiteAborted(message: "no fixture")"""))(testNode("adds", BuiltExecution.notRun))
        jsonOutputOfRunHolding(abortedRowSuite).node(NodeKind.Test, "adds").keys shouldBe Vector("kind", "name", "label", "failed", "outcome", "reason", "contents")
      }
    }

    "it never started in a suite that completed" should {
      "have the outcome aborted and the reason notRun, which the schema accepts" in {
        val json = jsonOutputOfEndedState(builtModule(Vector(runHolding(suiteNode("RowSuite")(testNode("adds", BuiltExecution.notRun))))))
        json.schemaValidRoot
        val adds = json.node(NodeKind.Test, "adds")
        (adds("outcome"), adds("reason")) shouldBe ((text("aborted"), text("notRun")))
      }
    }

    "its closing event carries no duration" should {
      "have no duration, though it has both times" in {
        val adds = addsOfRowSuite(BuiltExecution.succeeded.openedAt(100L).closedWithoutDurationAt(110L))
        adds.keys should contain allOf ("startedAt", "endedAt")
        adds.keys should not contain "duration"
      }
    }

    "its TestStarting's location is SeeStackDepthException" should {
      "take its location from its closing event" in {
        val adds = addsOfRowSuite(
          endedByFailure("TestFailed")
            .openedAt(100L, Some(SeeStackDepthException))
            .closedAt(110L, location = Some(TopOfMethod("samples.RowSuite", "def adds(): Unit")))
        )
        adds("location") shouldBe objectOf("className" -> text("samples.RowSuite"), "methodId" -> text("def adds(): Unit"))
      }
    }

    "neither its opening nor its closing event gives a location other than SeeStackDepthException" should {
      "have no location" in {
        val adds = addsOfRowSuite(endedByFailure("TestFailed").openedAt(100L).closedAt(110L, location = Some(SeeStackDepthException)))
        adds.keys should not contain "location"
      }
    }

    "its location is a line in a file whose path is not known" should {
      "give the file's name" in {
        val adds = addsOfRowSuite(BuiltExecution.succeeded.openedAt(100L, Some(LineInFile(7, "RowSuite.scala", None))))
        adds("location") shouldBe objectOf("fileName" -> text("RowSuite.scala"), "lineNumber" -> integer(7L))
      }
    }

    "its location is a line in a file compiled without file pathnames filled" should {
      "give the file's name" in {
        val adds = addsOfRowSuite(BuiltExecution.succeeded.openedAt(100L, Some(LineInFile(7, "RowSuite.scala", Some(Position.unfilledFilePathname)))))
        adds("location") shouldBe objectOf("fileName" -> text("RowSuite.scala"), "lineNumber" -> integer(7L))
      }
    }
  }

  "A scope node in the JSON output" when {

    "it is pending" should {
      "contain its values in a fixed order" in {
        val scope = queueScopeOfRowSuite(
          BuiltExecution.pending.openedAt(100L, Some(LineInFile(6, "RowSuite.scala", None)), threadName = "pool-1").closedWithoutDurationAt(104L)
        )()
        scope.keys shouldBe Vector("kind", "name", "label", "location", "failed", "outcome", "startedAt", "endedAt", "duration", "contents")
      }
    }

    "its ScopeOpened gives no location and its ScopeClosed gives one" should {
      "have no location" in {
        val scope = queueScopeOfRowSuite(BuiltExecution().openedAt(100L).closedAt(104L, location = Some(LineInFile(6, "RowSuite.scala", None))))()
        scope.keys should not contain "location"
      }
    }
  }

  private def testLocatedAt(name: String, location: LineInFile): BuiltNode.Test = testNode(name, BuiltExecution.succeeded.openedAt(0L, Some(location)))

  "A suite node in the JSON output" when {

    "it completed, and its tests' locations share one file" should {
      "contain its values in a fixed order, with that file in its location" in {
        val suite = rowSuiteNode(
          suiteNode(
            "RowSuite",
            BuiltExecution()
              .openedAt(100L, Some(TopOfClass("samples.RowSuite")), threadName = "pool-1")
              .closedAt(140L, durationMillis = Some(30L), threadName = "pool-2")
          )(
            testLocatedAt("adds", LineInFile(5, "RowSuite.scala", Some("/build/RowSuite.scala"))),
            testLocatedAt("subtracts", LineInFile(9, "RowSuite.scala", Some("/build/RowSuite.scala")))
          )
        )
        suite.keys shouldBe Vector("kind", "name", "suiteId", "location", "failed", "startedAt", "endedAt", "duration", "threadName", "contents")
        suite("kind") shouldBe text("suite")
        suite("suiteId") shouldBe text("samples.RowSuite")
        suite("location") shouldBe objectOf("className" -> text("samples.RowSuite"), "filePath" -> text("/build/RowSuite.scala"))
        suite("startedAt") shouldBe integer(100L)
        suite("endedAt") shouldBe integer(140L)
        suite("duration") shouldBe integer(30L)
        suite("threadName") shouldBe text("pool-1")
      }
    }

    "it aborted" should {
      "contain its values in a fixed order, its outcome before its message" in {
        val suite = rowSuiteNode(
          suiteNode(
            "RowSuite",
            endedByFailure("""SuiteAborted(message: "no fixture")""").openedAt(100L, threadName = "pool-1").closedAt(105L, durationMillis = Some(5L))
          )(testNode("adds", BuiltExecution.notRun))
        )
        suite.keys shouldBe Vector("kind", "name", "suiteId", "location", "failed", "outcome", "message", "startedAt", "endedAt", "duration", "threadName", "contents")
      }
    }

    "it completed and its SuiteCompleted carries no duration" should {
      "have no duration, though it has both times and its tests have durations" in {
        val suite = rowSuiteNode(
          suiteNode("RowSuite", BuiltExecution().openedAt(100L).closedWithoutDurationAt(140L))(
            testNode("adds", BuiltExecution.succeeded.openedAt(105L).closedAt(113L, durationMillis = Some(8L))),
            testNode("subtracts", BuiltExecution.succeeded.openedAt(120L).closedAt(129L, durationMillis = Some(9L)))
          )
        )
        suite("contents").items.map(_("duration")) shouldBe Vector(integer(8L), integer(9L))
        suite.keys should contain allOf ("startedAt", "endedAt")
        suite.keys should not contain "duration"
      }
    }

    "its tests' locations name different files" should {
      "give only its class name as its location" in {
        val suite = rowSuiteNode(
          suiteNode("RowSuite")(
            testLocatedAt("adds", LineInFile(5, "RowSuite.scala", None)),
            testLocatedAt("subtracts", LineInFile(9, "Helpers.scala", None))
          )
        )
        suite("location") shouldBe objectOf("className" -> text("samples.RowSuite"))
      }
    }

    "it is a test class that its run started on, and did not build a suite from" should {
      "contain the test class's fully qualified class name and the reason incomplete, which the schema accepts" in {
        val run = jsonOutputOf(stateAfterRunOf("""test class "samples.RowSuite" starting""")).schemaValidModule(module)("contents").only
        run("contents").only shouldBe objectOf(
          "kind" -> text("suite"),
          "name" -> text("samples.RowSuite"),
          "suiteId" -> text("samples.RowSuite"),
          "location" -> objectOf("className" -> text("samples.RowSuite")),
          "failed" -> bool(true),
          "outcome" -> text("aborted"),
          "reason" -> text("incomplete"),
          "contents" -> arrayOf()
        )
      }
    }
  }

  "A suite, scope or test node in the JSON output" when {

    "its run halted on a failure before it started" should {

      def nodeOfHaltedRun(kind: NodeKind, name: String): JsonValue = {
        val json = jsonOutputOf(stateOfHaltedCalculatorSuite)
        json.schemaValidRoot
        json.node(kind, name)
      }

      "have the outcome notRun and the reason haltOnFailure if it is a test" in {
        nodeOfHaltedRun(NodeKind.Test, "divides") shouldBe objectOf(
          "kind" -> text("test"),
          "name" -> text("divides"),
          "label" -> text("- divides"),
          "failed" -> bool(false),
          "outcome" -> text("notRun"),
          "reason" -> text("haltOnFailure"),
          "contents" -> arrayOf()
        )
      }

      "have the outcome notRun and the reason haltOnFailure, and contain its scopes and tests, if it is a scope" in {
        val scope = nodeOfHaltedRun(NodeKind.Scope, "A memory")
        scope.keys shouldBe Vector("kind", "name", "label", "failed", "outcome", "reason", "contents")
        (scope("failed"), scope("outcome"), scope("reason")) shouldBe ((bool(false), text("notRun"), text("haltOnFailure")))
        scope("contents").items.map(_("name")) shouldBe Vector(text("stores"), text("when full"))
      }

      "have the outcome notRun and the reason haltOnFailure, and contain its tests, if it is a nested suite" in {
        val suite = nodeOfHaltedRun(NodeKind.Suite, "RoundingSuite")
        suite.keys shouldBe Vector("kind", "name", "suiteId", "location", "failed", "outcome", "reason", "contents")
        (suite("failed"), suite("outcome"), suite("reason")) shouldBe ((bool(false), text("notRun"), text("haltOnFailure")))
        suite("contents").only("name") shouldBe text("rounds")
      }

      "have the outcome notRun and the reason haltOnFailure, but be failed, if it is a suite whose nested suite failed" in {
        val json = jsonOutputOf(stateOfNotRunSuiteWithFailedPathSpec)
        json.schemaValidRoot
        val suite = json.node(NodeKind.Suite, "AuditSuites")
        (suite("failed"), suite("outcome"), suite("reason")) shouldBe ((bool(true), text("notRun"), text("haltOnFailure")))
      }
    }
  }

  private def throwable(
    className: String,
    message: Option[String] = None,
    frames: Vector[DecodedStackFrame] = Vector.empty,
    cause: => Option[DecodedThrowable] = None,
    suppressed: Vector[DecodedThrowable] = Vector.empty
  ): DecodedThrowable =
    new DecodedThrowable(className, message, None, false, frames, cause, suppressed)

  private def stackDepthException(stackDepth: DecodedStackDepth): DecodedThrowable =
    new DecodedThrowable("org.scalatest.exceptions.TestFailedException", Some("failed"), Some(stackDepth), false, Vector.empty)

  private def runAbortedWith(thrown: DecodedThrowable): BuiltRun =
    builtRun(closing = Vector(TestEvent.RunAborted("boom", Some(thrown), None, None, None, "main", 500L)), ending = Some(RunOutcome.Aborted))

  private def recordOf(thrown: DecodedThrowable): JsonValue = runNodeOf(runAbortedWith(thrown))("throwable")

  "A message in the JSON output" when {

    "it carries a location and a throwable" should {
      "contain its values in a fixed order" in {
        val info: TestEvent.Message = TestEvent.InfoMessage("checked", Some(throwable("java.lang.IllegalStateException")), Some(LineInFile(9, "RowSuite.scala", None)), "pool-1", 120L)
        runNodeHolding(info)("output").only shouldBe objectOf(
          "kind" -> text("info"),
          "message" -> text("checked"),
          "at" -> integer(120L),
          "location" -> objectOf("fileName" -> text("RowSuite.scala"), "lineNumber" -> integer(9L)),
          "throwable" -> objectOf("id" -> integer(1L), "className" -> text("java.lang.IllegalStateException"), "stackTrace" -> arrayOf()),
          "threadName" -> text("pool-1")
        )
      }
    }

    "its message has leading and trailing white space" should {
      "contain it as sent" in {
        runNodeHolding(TestEvent.Note("  spaced  ", None, None, "main", 120L))("output").only("message") shouldBe text("  spaced  ")
      }
    }

    "its location is SeeStackDepthException" should {
      "have no location" in {
        runNodeHolding(TestEvent.AlertMessage("look", None, Some(SeeStackDepthException), "main", 120L))("output").only.keys should not contain "location"
      }
    }

    "it is sent in a suite on the suite's thread" should {
      "have no thread name" in {
        val suite = rowSuiteNode(
          suiteNode(
            "RowSuite",
            BuiltExecution().openedAt(100L, threadName = "main").withMessages(providedMessage("""InfoProvided(message: "in suite", threadName: "main")"""))
          )()
        )
        suite("output").only.keys should not contain "threadName"
      }
    }
  }

  "A test node with messages or a throwable in the JSON output" when {

    "it has messages" should {
      "contain them as its output after its contents" in {
        addsOfRowSuite(BuiltExecution.succeeded.withMessages(providedInfo("adding"))).keys.takeRight(2) shouldBe Vector("contents", "output")
      }
    }

    "it has no message" should {
      "have no output" in {
        addsOfRowSuite(BuiltExecution.succeeded).keys should not contain "output"
      }
    }

    "it failed with a throwable" should {
      "contain the throwable after its message" in {
        val adds = addsOfRowSuite(endedByFailure("""TestFailed(message: "failed", throwable: java.lang.IllegalStateException "failed")"""))
        adds.keys.dropWhile(_ != "message").take(2) shouldBe Vector("message", "throwable")
      }
    }

    "it is a test aborted by its DistributedTestRunnerSuite" should {
      "contain that SuiteAborted's throwable" in {
        val adds = addsOfRowSuite(endedByFailure("""SuiteAborted(message: "no teardown", throwable: java.lang.IllegalStateException "no teardown")"""))
        adds("throwable")("message") shouldBe text("no teardown")
      }
    }
  }

  "A run node of a run aborted with a throwable" should {
    "contain the throwable after its message" in {
      val runNode = runNodeOf(runAbortedWith(throwable("java.lang.IllegalStateException", Some("boom"))))
      runNode.keys.dropWhile(_ != "message").take(2) shouldBe Vector("message", "throwable")
      runNode("throwable") shouldBe objectOf("id" -> integer(1L), "className" -> text("java.lang.IllegalStateException"), "message" -> text("boom"), "stackTrace" -> arrayOf())
    }
  }

  "A throwable record in the JSON output" when {

    "it is a StackDepth exception whose failed code's path is not known" should {
      "give the file's name as its location" in {
        recordOf(stackDepthException(DecodedStackDepth(Some("RowSuite.scala"), None, Some(7))))("location") shouldBe
          objectOf("fileName" -> text("RowSuite.scala"), "lineNumber" -> integer(7L))
      }
    }

    "it is a StackDepth exception whose failed code was compiled without file pathnames filled" should {
      "give the file's name as its location" in {
        recordOf(stackDepthException(DecodedStackDepth(Some("RowSuite.scala"), Some(Position.unfilledFilePathname), Some(7))))("location") shouldBe
          objectOf("fileName" -> text("RowSuite.scala"), "lineNumber" -> integer(7L))
      }
    }

    "it is a StackDepth exception whose failed code is not known" should {
      "have neither a location nor a stack trace" in {
        recordOf(stackDepthException(DecodedStackDepth(None, None, None))).keys shouldBe Vector("id", "className", "message")
      }
    }

    "its frames have unknown files, unknown or negative line numbers and native methods" should {
      "omit each unknown value, and mark only a native frame" in {
        val frames = Vector(
          DecodedStackFrame("samples.Row", "add", Some("Row.scala"), Some(3), false, "samples.Row.add(Row.scala:3)"),
          DecodedStackFrame("samples.Row", "load", Some("Row.scala"), Some(-1), false, "samples.Row.load(Row.scala)"),
          DecodedStackFrame("samples.Row", "find", None, None, false, "samples.Row.find(Unknown Source)"),
          DecodedStackFrame("java.lang.Thread", "sleep", None, Some(-2), true, "java.lang.Thread.sleep(Native Method)")
        )
        recordOf(throwable("java.lang.IllegalStateException", frames = frames))("stackTrace") shouldBe arrayOf(
          objectOf("className" -> text("samples.Row"), "methodName" -> text("add"), "fileName" -> text("Row.scala"), "lineNumber" -> integer(3L)),
          objectOf("className" -> text("samples.Row"), "methodName" -> text("load"), "fileName" -> text("Row.scala")),
          objectOf("className" -> text("samples.Row"), "methodName" -> text("find")),
          objectOf("className" -> text("java.lang.Thread"), "methodName" -> text("sleep"), "isNative" -> JsonValue.Bool(true))
        )
      }
    }

    "its cause has a cause, and it has two suppressed throwables" should {
      "number them depth-first, the whole cause chain before the suppressed throwables" in {
        val record = recordOf(
          throwable(
            "Outer",
            cause = Some(throwable("Cause", cause = Some(throwable("RootCause")))),
            suppressed = Vector(throwable("FirstSuppressed"), throwable("SecondSuppressed"))
          )
        )
        record("id") shouldBe integer(1L)
        record("cause")("id") shouldBe integer(2L)
        record("cause")("cause")("id") shouldBe integer(3L)
        record("suppressed").items.map(_("id")) shouldBe Vector(integer(4L), integer(5L))
      }
    }

    "one throwable is both its cause and its suppressed throwable" should {
      "record it as the cause and refer to it as the suppressed throwable" in {
        val shared = throwable("Shared")
        val record = recordOf(throwable("Outer", cause = Some(shared), suppressed = Vector(shared)))
        record("cause")("id") shouldBe integer(2L)
        record("suppressed") shouldBe arrayOf(objectOf("ref" -> integer(2L)))
      }
    }

    "two throwables are alike but not the same object" should {
      "record each in full" in {
        val record = recordOf(throwable("Outer", cause = Some(throwable("Same", Some("same"))), suppressed = Vector(throwable("Same", Some("same")))))
        record("suppressed").only("id") shouldBe integer(3L)
      }
    }

    "it is its own cause" should {
      "refer to itself as its cause" in {
        lazy val itself: DecodedThrowable = throwable("Itself", cause = Some(itself))
        recordOf(itself)("cause") shouldBe objectOf("ref" -> integer(1L))
      }
    }

    "its cause chain is too long to recurse over" should {
      "record every throwable of the chain" in {
        val chainLength = 100000
        val outermost = (1 until chainLength).foldLeft(throwable("Innermost"))((cause, _) => throwable("Outer", cause = Some(cause)))
        val ids = Iterator.iterate(Option(recordOf(outermost)))(_.flatMap(_.get("cause"))).takeWhile(_.nonEmpty).flatten.map(_("id")).toVector
        ids.size shouldBe chainLength
        ids.last shouldBe integer(chainLength.toLong)
      }
    }

    "the same throwable is carried by two messages" should {
      "number each message's record from 1, referring to nothing in the other" in {
        val shared = throwable("Shared")
        val output = runNodeHolding(
          TestEvent.InfoMessage("first", Some(shared), None, "main", 110L),
          TestEvent.InfoMessage("second", Some(shared), None, "main", 120L)
        )("output")
        output.items.map(_("throwable")("id")) shouldBe Vector(integer(1L), integer(1L))
      }
    }
  }
}
