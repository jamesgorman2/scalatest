package org.scalatest.consolidation

import java.time.Duration
import org.scalactic.source.Position
import org.scalatest.events.DecodedEvent
import org.scalatest.events.DecodedStackDepth
import org.scalatest.events.DecodedStackFrame
import org.scalatest.events.DecodedThrowable
import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue
import org.scalatest.events.LineInFile
import org.scalatest.events.RunOutcome
import org.scalatest.events.SeeStackDepthException
import org.scalatest.events.Summary
import org.scalatest.events.TopOfClass
import org.scalatest.events.TopOfMethod
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class JsonWriterSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private def chunksWrittenForRootFailure(message: String): Vector[String] = {
    var chunks = Vector.empty[String]
    consolidatedRoot(attachments = Attachments.none.withFailure(message)).writeTo(JsonWriter(chunk => chunks :+= chunk))
    chunks
  }

  // The schema requires a root's times, which the consolidation always gives its root.
  private def jsonOutputOfTimedRoot(modules: ConsolidatedModule*): JsonOutputRoot =
    jsonOutputOf(consolidatedRoot(modules, times = timesBetween(at(0L), at(0L))))

  private def moduleNodeOf(module: ConsolidatedModule): JsonValue = jsonOutputOf(consolidatedRoot(Vector(module))).module

  private def runNodeOf(run: AssembledRun): JsonValue = jsonOutputOf(rootOfRuns(run)).runNode

  private def runNodeOf(eventStream: AssembledEventStream): JsonValue = runNodeOf(assembledRun(eventStream))

  private def runNodeHolding(messages: DecodedEvent.Message*): JsonValue =
    runNodeOf(assembledRun(output = messages.toVector.map(message => RunOutput.Message(ProvidedMessage.of(message)))))

  "A consolidation" when {

    "written with no JSON writer" should {
      "write the same human-readable output as one written with a JSON writer" in {
        val root = rootOfRuns(sqrtPropSpecRun)
        val withoutJson = linesWrittenFrom(root)(_.coloured)
        val withJson = new HumanReadableLines
        root.writeTo(new RecordingJsonWriter, withJson.coloured)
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
  }

  "The JSON output's root" when {

    "given a build tool, module selectors, a failure, output and times" should {
      "hold its module selectors, and its keys in a fixed order" in {
        val root = jsonOutputOf(
          consolidatedRoot(
            modules = Vector.empty,
            outcome = Some(NodeOutcome.Aborted),
            times = timesBetween(at(1000L), at(1600L)),
            attachments = Attachments.none.withOutput(CapturedLine.Stderr("discovering\n")).withFailure("discovery failed"),
            moduleSelectors = Vector(ModuleSelector("__.test", Vector(ModuleName("app.test"), module)), moduleSelectedAsItself)
          )
        ).root
        root.keys shouldBe
          Vector("kind", "scalaTestVersion", "buildTool", "moduleSelectors", "failed", "outcome", "failures", "startedAt", "endedAt", "duration", "contents", "output")
        root("moduleSelectors") shouldBe arrayOf(
          objectOf("selector" -> text("__.test"), "modules" -> arrayOf(text("app.test"), text("core.test"))),
          objectOf("selector" -> text("core.test"), "modules" -> arrayOf(text("core.test")))
        )
      }
    }

    "written from a root with only its start time" should {
      "have no end time or duration" in {
        val root = jsonOutputOf(consolidatedRoot(modules = Vector.empty, times = TimeRange.startingAt(at(1000L)))).root
        root("startedAt") shouldBe integer(1000L)
        root.keys should contain noneOf ("endedAt", "duration")
      }
    }

    "given no module selector" should {
      "hold an empty list of them" in {
        jsonOutputOf(consolidatedRoot()).root("moduleSelectors") shouldBe arrayOf()
      }
    }

    "given no failure and no output" should {
      "have no outcome, failures or output" in {
        jsonOutputOf(consolidatedRoot()).root.keys should contain noneOf ("outcome", "failures", "output")
      }
    }

    "given no failure or output, though a module was given both" should {
      "have no outcome, failures or output" in {
        val moduleAttachments = Attachments.none
          .withFailure("the module's tests did not start")
          .withOutput(CapturedLine.Stdout("loading samples.Noisy\n"))
        val json = jsonOutputOfTimedRoot(consolidatedModule(runs = Vector.empty, outcome = Some(NodeOutcome.Aborted), attachments = moduleAttachments))
        json.schemaValidRoot.keys should contain noneOf ("outcome", "failures", "output")
      }
    }

    "given failures and output, interleaved" should {
      "hold each in the order it was attached" in {
        val attachments = Attachments.none
          .withFailure("first failure")
          .withOutput(CapturedLine.Stderr("warn: slow discovery\n"))
          .withOutput(CapturedLine.Stdout("discovering tests\r\n"))
          .withFailure("second failure")
        val root = jsonOutputOf(consolidatedRoot(attachments = attachments)).root
        root("failures") shouldBe arrayOf(objectOf("message" -> text("first failure")), objectOf("message" -> text("second failure")))
        root("output") shouldBe arrayOf(
          objectOf("kind" -> text("stdio"), "stream" -> text("stderr"), "text" -> text("warn: slow discovery\n")),
          objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("discovering tests\r\n"))
        )
      }
    }

    "given a failure" should {
      "show the root as failed" in {
        jsonOutputOf(consolidatedRoot(attachments = Attachments.none.withFailure("discovery failed"))).root("failed") shouldBe bool(true)
      }
    }

    "given no failure, and holding a module that has not failed" should {
      "show the root as not failed" in {
        jsonOutputOf(consolidatedRoot()).root("failed") shouldBe bool(false)
      }
    }
  }

  private val startedAndEnded: TimeRange = timesBetween(at(2000L), at(2750L))

  "A module of the JSON output" when {

    "started and ended" should {
      "hold its times and its duration, then its run nodes" in {
        val moduleNode = moduleNodeOf(consolidatedModule(times = startedAndEnded))
        moduleNode.keys shouldBe Vector("kind", "name", "failed", "startedAt", "endedAt", "duration", "contents")
        moduleNode("kind") shouldBe text("module")
        moduleNode("name") shouldBe text("core.test")
        moduleNode("startedAt") shouldBe integer(2000L)
        moduleNode("endedAt") shouldBe integer(2750L)
        moduleNode("duration") shouldBe integer(750L)
      }
    }

    "ended without being started" should {
      "hold only its end time, with no duration" in {
        moduleNodeOf(consolidatedModule(times = TimeRange(None, Some(at(2750L))))).keys shouldBe Vector("kind", "name", "failed", "endedAt", "contents")
      }
    }

    "started and ended with no run" should {
      "be written with no run node" in {
        moduleNodeOf(consolidatedModule(runs = Vector.empty, times = startedAndEnded))("contents") shouldBe arrayOf()
      }
    }

    "given failures and output, interleaved, with its times and a run" should {
      "hold its outcome, failures, times, run node and output in that order, with failures and lines in the order attached" in {
        val attachments = Attachments.none
          .withFailure("first failure")
          .withOutput(CapturedLine.Stdout("loading samples.Noisy\n"))
          .withOutput(CapturedLine.Stderr("warn: slow discovery\r\n"))
          .withFailure("Test selector does not match any test: samples.*\nRun discoveredTestClasses to see available tests")
        val json = jsonOutputOfTimedRoot(consolidatedModule(outcome = Some(NodeOutcome.Aborted), times = startedAndEnded, attachments = attachments))
        json.schemaValidModule(module) shouldBe objectOf(
          "kind" -> text("module"),
          "name" -> text("core.test"),
          "failed" -> bool(true),
          "outcome" -> text("aborted"),
          "failures" -> arrayOf(
            objectOf("message" -> text("first failure")),
            objectOf("message" -> text("Test selector does not match any test: samples.*\nRun discoveredTestClasses to see available tests"))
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

    "given only output" should {
      "hold its output, with no outcome and no failures" in {
        val json = jsonOutputOfTimedRoot(consolidatedModule(runs = Vector.empty, attachments = Attachments.none.withOutput(CapturedLine.Stdout("loading samples.Noisy\n"))))
        json.schemaValidModule(module).keys shouldBe Vector("kind", "name", "failed", "contents", "output")
      }
    }

    "given a failure but no run" should {
      "be written with no run node, aborted with that failure" in {
        val json = jsonOutputOfTimedRoot(
          consolidatedModule(runs = Vector.empty, outcome = Some(NodeOutcome.Aborted), attachments = Attachments.none.withFailure("core.test.compile failed"))
        )
        val broken = json.schemaValidModule(module)
        (broken("contents"), broken("outcome"), broken("failures")) shouldBe
          ((arrayOf(), text("aborted"), arrayOf(objectOf("message" -> text("core.test.compile failed")))))
      }
    }

    "given a failure but no run, and another module given no failure" should {
      "give the other module no outcome, failures or output" in {
        val brokenModule = consolidatedModule(
          runs = Vector.empty,
          name = ModuleName("broken.test"),
          outcome = Some(NodeOutcome.Aborted),
          attachments = Attachments.none.withFailure("broken.test.compile failed")
        )
        val json = jsonOutputOfTimedRoot(brokenModule, consolidatedModule())
        json.schemaValidModule(module).keys should contain noneOf ("outcome", "failures", "output")
      }
    }

    "given a failure" should {
      "show the module as failed" in {
        moduleNodeOf(consolidatedModule(attachments = Attachments.none.withFailure("core.test.compile failed")))("failed") shouldBe bool(true)
      }
    }

    "given no failure, and holding a run that has not failed" should {
      "show the module as not failed" in {
        moduleNodeOf(consolidatedModule())("failed") shouldBe bool(false)
      }
    }
  }

  "The ScalaTest version the library gives" should {
    "be the one the JSON output's root writes as its scalaTestVersion" in {
      jsonOutputOfTimedRoot(consolidatedModule()).schemaValidRoot("scalaTestVersion") shouldBe text(Consolidation.scalaTestVersion)
    }
  }

  "A run node of the JSON output" when {

    "its run reported every run-level event and a captured line" should {
      "hold its values in a fixed order" in {
        val summary = Summary(1, 2, 3, 4, 5, 6, 7, 8)
        val run = assembledRun(
          assembledEventStream(
            recordedOutcome = Some(RunOutcome.Aborted),
            starting = Some(DecodedEvent.RunStarting(3, Map("zone" -> "UTC", "greeting" -> "hello"), None, "main", 100L)),
            discovery = Some(RunDiscovery(at(110L), Some(Duration.ofMillis(15L)))),
            closing = Some(RunClosing(at(500L), Some(Duration.ofMillis(400L)), Some(summary))),
            abort = Some(DecodedEvent.RunAborted("boom", None, Some(400L), Some(summary), None, "main", 500L))
          ),
          output = Vector(stdout("dividing\n"))
        )
        runNodeCarrying(Some(NodeOutcome.Aborted), run) shouldBe objectOf(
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
        runNodeOf(assembledEventStream(starting = Some(DecodedEvent.RunStarting(0, Map.empty, None, "main", 100L)))).keys should not contain "testCount"
      }
    }

    "its run reported no run-level event" should {
      "hold only its kind, number, whether it failed and its contents" in {
        runNodeOf(assembledRun()) shouldBe objectOf("kind" -> text("run"), "number" -> integer(1L), "failed" -> bool(false), "contents" -> arrayOf())
      }
    }

    "its closing and its RunAborted give different times" should {
      "take its end time and duration from its closing" in {
        val runNode = runNodeOf(
          assembledEventStream(
            closing = Some(RunClosing(at(200L), Some(Duration.ofMillis(10L)), summary = None)),
            abort = Some(DecodedEvent.RunAborted("late", None, Some(20L), None, None, "main", 300L))
          )
        )
        runNode("endedAt") shouldBe integer(200L)
        runNode("duration") shouldBe integer(10L)
      }
    }

    "its run carries the reason process failed, though its runEnded event recorded it as completed" should {
      "hold the reason processFailed" in {
        runNodeCarrying(Some(NodeOutcome.Aborted), runEndedAs(RunOutcome.Completed)(), reason = Some(RunAbortReason.ProcessFailed))("reason") shouldBe
          text("processFailed")
      }
    }

    "its run has the outcome aborted, but its event stream holds no RunAborted" should {
      "have no message" in {
        runNodeCarrying(Some(NodeOutcome.Aborted), assembledRun(assembledEventStream(recordedOutcome = Some(RunOutcome.Aborted), abort = None))).keys should not contain "message"
      }
    }

    "given lines captured from its processes" should {
      "hold them in the order the run holds them, each with its terminator" in {
        val runNode = runNodeOf(assembledRun(output = Vector(stdout("before\n"), stderr("after\r\n"), stdout("unterminated"))))
        runNode("output") shouldBe arrayOf(
          objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("before\n")),
          objectOf("kind" -> text("stdio"), "stream" -> text("stderr"), "text" -> text("after\r\n")),
          objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("unterminated"))
        )
      }
    }

    "given no captured line" should {
      "have no output" in {
        runNodeOf(assembledRun()).keys should not contain "output"
      }
    }

    "its run has the outcome aborted" should {
      "show the run as failed" in {
        runNodeCarrying(Some(NodeOutcome.Aborted), runEndedAs(RunOutcome.Aborted)())("failed") shouldBe bool(true)
      }
    }

    "its run completed and holds no suite" should {
      "show the run as not failed" in {
        runNodeOf(assembledRun())("failed") shouldBe bool(false)
      }
    }
  }

  private def nodeOfRowSuiteHolding(kind: NodeKind, name: String)(children: BuiltNode*): JsonValue =
    jsonOutputOfRunHolding(suiteNode("RowSuite")(children*)).node(kind, name)

  private def addsOfRowSuite(addsExecution: BuiltExecution): JsonValue = nodeOfRowSuiteHolding(NodeKind.Test, "adds")(testNode("adds", addsExecution))

  private def rowSuiteNode(rowSuite: BuiltNode.Suite): JsonValue = jsonOutputOfRunHolding(rowSuite).node(NodeKind.Suite, "RowSuite")

  private def queueScopeOfRowSuite(queueExecution: BuiltExecution): JsonValue =
    nodeOfRowSuiteHolding(NodeKind.Scope, "A Queue")(scopeNode("A Queue", queueExecution)())

  private def queueScopeHolding(test: BuiltNode.Test): JsonValue = nodeOfRowSuiteHolding(NodeKind.Scope, "A Queue")(scopeNode("A Queue")(test))

  "A test node in the JSON output" when {

    "it started and succeeded" should {
      "hold its values in a fixed order" in {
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
      "hold its values in a fixed order, its outcome before its message" in {
        val adds = addsOfRowSuite(
          endedByFailure("""TestFailed(message: "2 did not equal 3")""")
            .openedAt(100L, Some(LineInFile(7, "RowSuite.scala", None)), threadName = "pool-1")
            .closedAt(110L, durationMillis = Some(8L))
        )
        adds.keys shouldBe Vector("kind", "name", "label", "location", "failed", "outcome", "message", "startedAt", "endedAt", "duration", "threadName", "contents")
      }
      "show the test as failed" in {
        addsOfRowSuite(endedByFailure("TestFailed"))("failed") shouldBe bool(true)
      }
    }

    "it never started in a suite that aborted" should {
      "hold its values in a fixed order, its outcome before its reason" in {
        val abortedRowSuite = suiteNode("RowSuite", endedByFailure("""SuiteAborted(message: "no fixture")"""))(testNode("adds", BuiltExecution.notRun))
        jsonOutputOfRunHolding(abortedRowSuite).node(NodeKind.Test, "adds").keys shouldBe Vector("kind", "name", "label", "failed", "outcome", "reason", "contents")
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
      "hold its values in a fixed order" in {
        val scope = queueScopeOfRowSuite(
          BuiltExecution.pending.openedAt(100L, Some(LineInFile(6, "RowSuite.scala", None)), threadName = "pool-1").closedWithoutDurationAt(104L)
        )
        scope.keys shouldBe Vector("kind", "name", "label", "location", "failed", "outcome", "startedAt", "endedAt", "duration", "contents")
      }
    }

    "its ScopeOpened gives no location and its ScopeClosed gives one" should {
      "have no location" in {
        val scope = queueScopeOfRowSuite(BuiltExecution().openedAt(100L).closedAt(104L, location = Some(LineInFile(6, "RowSuite.scala", None))))
        scope.keys should not contain "location"
      }
    }

    "it holds a test that failed" should {
      "show the scope as failed" in {
        queueScopeHolding(testNode("dequeues", endedByFailure("TestFailed")))("failed") shouldBe bool(true)
      }
    }

    "its tests succeeded" should {
      "show the scope as not failed" in {
        queueScopeHolding(testNode("dequeues", BuiltExecution.succeeded))("failed") shouldBe bool(false)
      }
    }
  }

  private def testLocatedAt(name: String, location: LineInFile): BuiltNode.Test = testNode(name, BuiltExecution.succeeded.openedAt(0L, Some(location)))

  "A suite node in the JSON output" when {

    "it completed, and its tests' locations share one file" should {
      "hold its values in a fixed order, with that file in its location" in {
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
      "hold its values in a fixed order, its outcome before its message" in {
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

    "none of its scopes and tests failed" should {
      "show the suite as not failed" in {
        rowSuiteNode(suiteNode("RowSuite")(testNode("adds", BuiltExecution.succeeded)))("failed") shouldBe bool(false)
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

  private def runAbortedWith(thrown: DecodedThrowable): AssembledEventStream =
    assembledEventStream(recordedOutcome = Some(RunOutcome.Aborted), abort = Some(DecodedEvent.RunAborted("boom", Some(thrown), None, None, None, "main", 500L)))

  private def recordOf(thrown: DecodedThrowable): JsonValue = runNodeOf(runAbortedWith(thrown))("throwable")

  "A message in the JSON output" when {

    "it carries a location and a throwable" should {
      "hold its values in a fixed order" in {
        val info: DecodedEvent.Message = DecodedEvent.InfoProvided("checked", Some(throwable("java.lang.IllegalStateException")), Some(LineInFile(9, "RowSuite.scala", None)), "pool-1", 120L)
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
      "hold it as sent" in {
        runNodeHolding(DecodedEvent.NoteProvided("  spaced  ", None, None, "main", 120L))("output").only("message") shouldBe text("  spaced  ")
      }
    }

    "its location is SeeStackDepthException" should {
      "have no location" in {
        runNodeHolding(DecodedEvent.AlertProvided("look", None, Some(SeeStackDepthException), "main", 120L))("output").only.keys should not contain "location"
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
      "hold them as its output after its contents" in {
        addsOfRowSuite(BuiltExecution.succeeded.withMessages(providedInfo("adding"))).keys.takeRight(2) shouldBe Vector("contents", "output")
      }
    }

    "it has no message" should {
      "have no output" in {
        addsOfRowSuite(BuiltExecution.succeeded).keys should not contain "output"
      }
    }

    "it failed with a throwable" should {
      "hold the throwable after its message" in {
        val adds = addsOfRowSuite(endedByFailure("""TestFailed(message: "failed", throwable: java.lang.IllegalStateException "failed")"""))
        adds.keys.dropWhile(_ != "message").take(2) shouldBe Vector("message", "throwable")
      }
    }

    "it is a test aborted by its DistributedTestRunnerSuite" should {
      "hold that SuiteAborted's throwable" in {
        val adds = addsOfRowSuite(endedByFailure("""SuiteAborted(message: "no teardown", throwable: java.lang.IllegalStateException "no teardown")"""))
        adds("throwable")("message") shouldBe text("no teardown")
      }
    }
  }

  "A run node of a run aborted with a throwable" should {
    "hold the throwable after its message" in {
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
          DecodedEvent.InfoProvided("first", Some(shared), None, "main", 110L),
          DecodedEvent.InfoProvided("second", Some(shared), None, "main", 120L)
        )("output")
        output.items.map(_("throwable")("id")) shouldBe Vector(integer(1L), integer(1L))
      }
    }
  }
}
