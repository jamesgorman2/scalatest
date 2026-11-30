package org.scalatest.tools

import java.nio.file.Paths
import scala.util.Try
import org.scalatest.GivenWhenThen
import org.scalatest.Suite
import org.scalatest.events.AlertProvided
import org.scalatest.events.DecodedEvent
import org.scalatest.events.DecodedThrowable
import org.scalatest.events.Event
import org.scalatest.events.EventLogComparison
import org.scalatest.events.InfoProvided
import org.scalatest.events.JsonReader
import org.scalatest.events.JsonValue
import org.scalatest.events.JsonWriter
import org.scalatest.events.MarkupProvided
import org.scalatest.events.NoteProvided
import org.scalatest.events.RunCompleted
import org.scalatest.events.RunStarting
import org.scalatest.events.SuiteCompleted
import org.scalatest.events.SuiteStarting
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestFailed
import org.scalatest.events.TestStarting
import org.scalatest.events.TestSucceeded
import org.scalatest.exceptions.StackDepth
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import samples.MessageCallTimes
import samples.ReportsText

final class TestEventLogEventsSpec extends AnyFeatureSpec with GivenWhenThen with Matchers with TestEventLogRuns {

  import TestEventLogEventsSpec.*

  private def escapedForJsonAndNotation(text: String): String = {
    val backslash = 92.toChar.toString
    text.flatMap {
      case '\n' => backslash + "n"
      case '\r' => backslash + "r"
      case '\t' => backslash + "t"
      case '"' => backslash + "\""
      case c if c == 92.toChar => backslash + backslash
      case c if c < ' ' || c > '~' => backslash + "u%04X".format(c.toInt)
      case c => c.toString
    }
  }

  private def newInstanceOf(suiteClassName: String): Suite =
    Class.forName(suiteClassName).getDeclaredConstructor().newInstance().asInstanceOf[Suite]

  private final case class RunWithEventLog(reported: Vector[Event], linesOfTestEvents: Vector[String], messageCallTimes: Vector[(Long, Long)]) {

    lazy val decodedTestEvents: Vector[DecodedEvent] =
      linesOfTestEvents.map(TestEventLogDecoder.decode).collect { case TestEventLogEvent.ScalaTestEvent(_, event) => event }
  }

  private final case class ReportedText(description: String, suiteClassName: String, textAsWritten: String)

  private val keysOfEveryTestEvent = Set("item", "executions")

  private def isTestPlace(place: JsonValue): Boolean = {
    place match {
      case JsonValue.Object(fields) => fields.exists((key, _) => key == "test")
      case _ => false
    }
  }

  private def isTestNode(node: JsonValue): Boolean = {
    node match {
      case JsonValue.Array(places) => places.lastOption.exists(isTestPlace)
      case _ => false
    }
  }

  private def fieldsOfTestEvent(line: String): Option[Vector[(String, JsonValue)]] =
    Try(JsonReader.read(line)).toOption
      .collect { case JsonValue.Object(fields) => fields }
      .filter(fields => fields.exists((key, value) => key == "node" && isTestNode(value)))

  private def eventNameIn(fields: Vector[(String, JsonValue)]): Option[String] =
    fields.collectFirst { case ("event", JsonValue.Text(eventName)) => eventName }

  private def linesOfTestEvents(lines: Seq[String]): Vector[String] =
    lines.toVector.filter(line => fieldsOfTestEvent(line).nonEmpty)

  private def lineWithoutItemAndExecutions(fields: Vector[(String, JsonValue)]): String =
    JsonWriter.write(JsonValue.Object(fields.filterNot((key, _) => keysOfEveryTestEvent.contains(key))))

  private def namedFieldsOfTestEvents(eventClasses: Set[Class[? <: Event]], lines: Seq[String]): Vector[String] = {
    val eventNames = eventClasses.map(_.getSimpleName)
    lines.toVector
      .flatMap(fieldsOfTestEvent)
      .filter(fields => eventNameIn(fields).exists(eventNames.contains))
      .map(lineWithoutItemAndExecutions)
  }

  private val messageAsWritten = """"message":"((?:[^"\\]|\\.)*)"""".r

  private def messagesAsWritten(runWithEventLog: RunWithEventLog): Vector[String] =
    runWithEventLog.linesOfTestEvents.flatMap(line => messageAsWritten.findFirstMatchIn(line).map(_.group(1)))

  private def testFailedOf(reported: Vector[Event]): TestFailed =
    reported.collectFirst { case failed: TestFailed => failed }.getOrElse(fail("the reporters were told of no TestFailed"))

  private def throwableOfTestFailed(runWithEventLog: RunWithEventLog): DecodedThrowable =
    runWithEventLog.decodedTestEvents.collectFirst { case failed: DecodedEvent.TestFailed => failed.throwable }.flatten.getOrElse(fail("no TestFailed holds a throwable"))

  private def eventScenarios(
    scenario: String,
    suite: String,
    suiteClassName: String,
    eventLogHolds: String,
    eventClassesTheStepNames: Set[Class[? <: Event]],
    stated: StatedRun,
    furtherChecksOfRun: RunWithEventLog => Unit = _ => ()
  ): Unit = {
    Scenario(scenario) {
      Given(suite)
      When("a build tool runs it without the runner argument")
      val runWithoutEventLog = runThroughSuiteRunner(newInstanceOf(suiteClassName), withEventLog = false)

      Then(ReportersAreTold.inOrder(stated.reported))
      ReportedEvents.of(runWithoutEventLog.reported) shouldBe stated.reported

      When("a build tool runs it with the runner argument")
      val (runWithEventLog, messageCallTimes) =
        MessageCallTimes.recordedIn(runThroughSuiteRunner(newInstanceOf(suiteClassName), withEventLog = true))
      val lines = runWithEventLog.eventLogLines.getOrElse(fail("the run kept no event log"))

      Then(s"the event log is $eventLogHolds")
      val statedFields = namedFieldsOfTestEvents(eventClassesTheStepNames, stated.eventLogInFormat)
      statedFields should not be empty
      StatedLines.mismatchWhenIs(namedFieldsOfTestEvents(eventClassesTheStepNames, lines), statedFields) shouldBe None
      furtherChecksOfRun(RunWithEventLog(runWithEventLog.reported, linesOfTestEvents(lines), messageCallTimes))
    }

    Scenario(s"The decoder reads the event log of: $scenario") {
      When("the decoder is given the lines of that event log")
      val events = decoded(stated.linesTheDecoderReads)

      Then(s"it yields $eventLogHolds")
      EventLogComparison.mismatchWhenIs(events, built(stated.eventLogInNotation)) shouldBe None
    }
  }

  private val messagesInOrderOfCall = List(
    "InfoProvided" -> "InfoProvided(message: \"checked size\")" -> """"message":"checked size",""",
    "NoteProvided" -> "NoteProvided(message: \"a note\")" -> """"message":"a note",""",
    "AlertProvided" -> "AlertProvided(message: \"an alert\")" -> """"message":"an alert",""",
    "MarkupProvided" -> "MarkupProvided(text: \"*markup*\")" -> """"text":"*markup*","""
  )

  private def messagesSpec(suiteClassName: String, reportedMessagesAndClose: Vector[String], fails: Boolean): StatedRun = {
    val closingName = if (fails) "TestFailed" else "TestSucceeded"
    val suite = SuiteOfOneTest("MessagesSpec", suiteClassName, "is empty")
    def eventLogClosingWith(closingFields: String): List[String] =
      frameworkRunOfOneTest(
        suite,
        (ofTest("TestStarting") :: messagesInOrderOfCall.map { case ((name, _), fields) => ofTest(name, fields) }) :+ ofTest(closingName, closingFields)*
      )
    StatedRun(
      Vector("RunStarting", "SuiteStarting MessagesSpec", "TestStarting is empty") ++ reportedMessagesAndClose ++
        Vector("SuiteCompleted MessagesSpec", "RunCompleted"),
      notationOfOneTest(
        suite,
        ("TestStarting" :: messagesInOrderOfCall.map { case ((_, notation), _) => notation }) :+ closingName*
      ),
      eventLogClosingWith(""),
      decoderLinesOverride = Option.when(fails)(eventLogClosingWith(""""message":"not empty","""))
    )
  }

  private val recordingInfoAndMarkup = ", recording InfoProvided checked size, MarkupProvided *markup*"

  private def reportedByAnyFunSpec(fails: Boolean): Vector[String] = {
    val closing = if (fails) s"TestFailed is empty: not empty$recordingInfoAndMarkup" else s"TestSucceeded is empty$recordingInfoAndMarkup"
    Vector("NoteProvided a note", "AlertProvided an alert", closing)
  }

  private def reportedByPathStyleSpec(fails: Boolean): Vector[String] = {
    // For a path-style test, ScalaTest 3.2.20 reports only its infos, and only inside its closing event.
    Vector(if (fails) "TestFailed is empty: not empty, recording InfoProvided checked size" else "TestSucceeded is empty, recording InfoProvided checked size")
  }

  private def messageTimeStampsArePlacedInTheirCalls(runWithEventLog: RunWithEventLog): Unit = {
    And("each message's timestamp is the time the test called it")
    val timeStamps = runWithEventLog.decodedTestEvents.collect {
      case info: DecodedEvent.InfoProvided => info.timeStamp
      case note: DecodedEvent.NoteProvided => note.timeStamp
      case alert: DecodedEvent.AlertProvided => alert.timeStamp
      case markup: DecodedEvent.MarkupProvided => markup.timeStamp
    }
    val callTimes = runWithEventLog.messageCallTimes
    callTimes should have size 4
    timeStamps.zip(callTimes).filterNot { case (timeStamp, (before, after)) => before <= timeStamp && timeStamp <= after } shouldBe Vector.empty
  }

  Feature("Messages") {

    val rows = List(
      ("an AnyFunSpec", "succeeds", "samples.SucceedingMessagesFunSpec", reportedByAnyFunSpec(fails = false), false),
      ("an AnyFunSpec", "fails", "samples.FailingMessagesFunSpec", reportedByAnyFunSpec(fails = true), true),
      (
        "an AnyFunSpec that overrides runTest to pass super.runTest its args with args.reporter wrapped in a reporter that forwards each event",
        "succeeds",
        "samples.ForwardingMessagesFunSpec",
        reportedByAnyFunSpec(fails = false),
        false
      ),
      ("a PathAnyFunSpec", "succeeds", "samples.SucceedingMessagesPathFunSpec", reportedByPathStyleSpec(fails = false), false),
      ("a PathAnyFunSpec", "fails", "samples.FailingMessagesPathFunSpec", reportedByPathStyleSpec(fails = true), true),
      ("a PathAnyFreeSpec", "succeeds", "samples.SucceedingMessagesPathFreeSpec", reportedByPathStyleSpec(fails = false), false),
      ("a PathAnyFreeSpec", "fails", "samples.FailingMessagesPathFreeSpec", reportedByPathStyleSpec(fails = true), true)
    )

    rows.foreach { (style, outcome, suiteClassName, reportedMessagesAndClose, fails) =>
      eventScenarios(
        s"MessagesSpec, $style: a test that $outcome",
        s"$style whose test is empty calls info, note, alert and markup in that order, then $outcome",
        suiteClassName,
        "the test's start, its four messages in the order the test called them and its close, and no other message assigned to the test",
        Set(classOf[TestStarting], classOf[InfoProvided], classOf[NoteProvided], classOf[AlertProvided], classOf[MarkupProvided], classOf[TestSucceeded], classOf[TestFailed]),
        messagesSpec(suiteClassName, reportedMessagesAndClose, fails),
        messageTimeStampsArePlacedInTheirCalls
      )
    }
  }

  Feature("What the event log keeps of each event") {

    val texts = List(
      ReportedText("a text of two lines", "samples.TwoLinesTextSuite", """first line\nsecond line"""),
      ReportedText("a text beyond ASCII", "samples.NonAsciiTextSuite", "\u00fc \u00df \u65e5\u672c \u2713"),
      ReportedText("a text holding a lone surrogate", "samples.LoneSurrogateTextSuite", """a lone surrogate \uD800"""),
      ReportedText("a text holding a tab and a carriage return", "samples.ControlCharactersTextSuite", """tab\tand carriage return\r"""),
      ReportedText("an empty text", "samples.EmptyTextSuite", "")
    )

    texts.foreach { reportedText =>
      val text = newInstanceOf(reportedText.suiteClassName).asInstanceOf[ReportsText].text
      val suite = SuiteOfOneTest("TextSuite", reportedText.suiteClassName, "reports")
      def eventLogWithMessage(messageInFormat: String): List[String] = {
        val messageField = s""""message":"$messageInFormat","""
        frameworkRunOfOneTest(suite, ofTest("TestStarting"), ofTest("InfoProvided", messageField), ofTest("TestFailed", messageField))
      }
      eventScenarios(
        s"Text: ${reportedText.description}",
        s"an AnyFunSuite whose test reports calls info with ${reportedText.description}, then fails with it",
        reportedText.suiteClassName,
        "the test's info and its failure, each with the text exactly as the test passed it",
        Set(classOf[InfoProvided], classOf[TestFailed]),
        StatedRun(
          Vector(
            "RunStarting",
            "SuiteStarting TextSuite",
            "TestStarting reports",
            s"TestFailed reports: $text, recording InfoProvided $text",
            "SuiteCompleted TextSuite",
            "RunCompleted"
          ),
          notationOfOneTest(
            suite,
            "TestStarting",
            s"InfoProvided(message: \"${escapedForJsonAndNotation(text)}\")",
            s"TestFailed(message: \"${escapedForJsonAndNotation(text)}\")"
          ),
          eventLogWithMessage(reportedText.textAsWritten),
          decoderLinesOverride = Some(eventLogWithMessage(escapedForJsonAndNotation(text)))
        ),
        runWithEventLog => messagesAsWritten(runWithEventLog) shouldBe Vector(reportedText.textAsWritten, reportedText.textAsWritten)
      )
    }

    val throwSuiteThrown =
      """java.lang.IllegalStateException "outer" suppressing [java.lang.RuntimeException "closing"] caused by java.io.IOException "inner""""

    eventScenarios(
      "A cause chain with a suppressed throwable",
      "an AnyFunSuite whose test throws an IllegalStateException whose cause is an IOException and which suppresses a RuntimeException",
      "samples.ThrowSuite",
      "the test's failure, holding the thrown throwable, its suppressed throwable and its cause",
      Set(classOf[TestFailed]),
      StatedRun(
        Vector("RunStarting", "SuiteStarting ThrowSuite", "TestStarting throws", "TestFailed throws: outer", "SuiteCompleted ThrowSuite", "RunCompleted"),
        throwSuiteInNotation(throwSuiteThrown),
        frameworkRunOfOneFailedTest(
          throwSuite,
          """"throwable":{"className":"java.lang.IllegalStateException","""
            + """"cause":{"className":"java.io.IOException"},"""
            + """"suppressed":[{"className":"java.lang.RuntimeException"}]},"""
        ),
        decoderLinesOverride = Some(
          throwSuiteTheDecoderReads(
            """{"id":1,"className":"java.lang.IllegalStateException","message":"outer","""
              + """"cause":{"id":2,"className":"java.io.IOException","message":"inner"},"""
              + """"suppressed":[{"id":3,"className":"java.lang.RuntimeException","message":"closing"}]}"""
          )
        )
      ),
      { runWithEventLog =>
        And("each of the three throwables holds every frame of the corresponding thrown object, each frame with the text StackTraceElement.toString gives it")
        val thrown = testFailedOf(runWithEventLog.reported).throwable.getOrElse(fail("the TestFailed holds no throwable"))
        val decoded = throwableOfTestFailed(runWithEventLog)
        def framesOf(throwable: Throwable): Vector[String] = throwable.getStackTrace.toVector.map(_.toString)
        decoded.frames shouldBe framesOf(thrown)
        decoded.suppressed.map(_.frames) shouldBe Vector(framesOf(thrown.getSuppressed.head))
        decoded.cause.map(_.frames) shouldBe Some(framesOf(thrown.getCause))
      }
    )

    def failSuite(
      suiteClassName: String,
      throwableInNotation: String,
      testFailedInFormat: String,
      testFailedTheDecoderReads: String,
      reportedFailure: String
    ): StatedRun = {
      val suite = SuiteOfOneTest("FailSuite", suiteClassName, "t")
      StatedRun(
        Vector("RunStarting", "SuiteStarting FailSuite", "TestStarting t", s"TestFailed t: $reportedFailure", "SuiteCompleted FailSuite", "RunCompleted"),
        notationOfOneTest(suite, "TestStarting", s"TestFailed($throwableInNotation)"),
        frameworkRunOfOneFailedTest(suite, testFailedInFormat),
        decoderLinesOverride = Some(frameworkRunOfOneFailedTest(suite, testFailedTheDecoderReads))
      )
    }

    val pathnameUnfilled = "Please set the environment variable SCALACTIC_FILL_FILE_PATHNAMES to yes at compile time to enable this feature."

    eventScenarios(
      "A StackDepth exception",
      "an AnyFunSuite in file FailSuite.scala whose test t calls fail(\"boom\") at line 7",
      "samples.FailSuite",
      "the test's failure, holding a TestFailedException that gives the failed code's file, pathname and line",
      Set(classOf[TestFailed]),
      failSuite(
        "samples.FailSuite",
        """throwable: org.scalatest.exceptions.TestFailedException "boom" at FailSuite.scala:7""",
        """"throwable":{"className":"org.scalatest.exceptions.TestFailedException","stackDepth":{"fileName":"FailSuite.scala","lineNumber":7}},""",
        """"message":"boom","throwable":{"id":1,"className":"org.scalatest.exceptions.TestFailedException","message":"boom","stackDepth":{"fileName":"FailSuite.scala","filePathname":"/work/samples/FailSuite.scala","lineNumber":7}},""",
        "boom"
      ),
      { runWithEventLog =>
        And("the throwable's file pathname is the pathname of samples/FailSuite.scala that the run's reporters are told")
        val toldPathname = testFailedOf(runWithEventLog.reported).throwable.collect { case failed: StackDepth => failed.failedCodeFilePathname }.flatten
        toldPathname should not be empty
        throwableOfTestFailed(runWithEventLog).stackDepth.flatMap(_.filePathname) shouldBe toldPathname
        toldPathname.foreach { pathname =>
          if (pathname == pathnameUnfilled) {
            info("FailSuite.scala was compiled without SCALACTIC_FILL_FILE_PATHNAMES=yes, so the path's file name cannot be checked")
          } else {
            Paths.get(pathname).endsWith(Paths.get("samples", "FailSuite.scala")) shouldBe true
          }
        }
      }
    )

    eventScenarios(
      "A property check failure",
      "an AnyFunSuite whose test t runs a forAll from TableDrivenPropertyChecks whose property fails",
      "samples.PropertyCheckFailSuite",
      "the test's failure, holding a throwable marked a property check failure",
      Set(classOf[TestFailed]),
      failSuite(
        "samples.PropertyCheckFailSuite",
        "throwable: org.scalatest.exceptions.TableDrivenPropertyCheckFailedException property check",
        """"throwable":{"propertyCheck":true},""",
        """"message":"the property failed","throwable":{"id":1,"className":"org.scalatest.exceptions.TableDrivenPropertyCheckFailedException","message":"the property failed","propertyCheck":true},""",
        PropertyCheckFailure.reportedMessage
      )
    )

    eventScenarios(
      "A throwable whose message is null",
      "an AnyFunSuite whose test t throws new RuntimeException()",
      "samples.NullMessageFailSuite",
      "the test's failure, holding a RuntimeException with no message",
      Set(classOf[TestFailed]),
      failSuite(
        "samples.NullMessageFailSuite",
        "throwable: java.lang.RuntimeException null",
        """"throwable":{"className":"java.lang.RuntimeException"},""",
        """"message":"","throwable":{"id":1,"className":"java.lang.RuntimeException"},""",
        NullMessageFailure.reportedMessage
      ),
      { runWithEventLog =>
        And("the throwable has no message")
        throwableOfTestFailed(runWithEventLog).message shouldBe None
      }
    )

    eventScenarios(
      "An assertion with analysis",
      "an AnyFunSuite whose test t asserts that two instances of a case class differing in one field are equal",
      "samples.AnalysisFailSuite",
      "the test's failure, holding its analysis",
      Set(classOf[TestFailed]),
      failSuite(
        "samples.AnalysisFailSuite",
        s"analysis: [\"${AnalysisFailure.analysis}\"]",
        s""""analysis":["${AnalysisFailure.analysis}"],""",
        s""""message":"${AnalysisFailure.reportedMessage}","analysis":["${AnalysisFailure.analysis}"],""",
        AnalysisFailure.reportedMessage
      ),
      { runWithEventLog =>
        And("the analysis is the analysis that the TestFailed the emitter receives for the test carries, which the recording reporter receives too")
        val logged = runWithEventLog.decodedTestEvents.collectFirst { case failed: DecodedEvent.TestFailed => failed.analysis }
        logged shouldBe Some(testFailedOf(runWithEventLog.reported).analysis)
      }
    )
  }
}

private object PropertyCheckFailure {
  val reportedMessage: String = List(
    "TestFailedException was thrown during property evaluation. (FailSuite.scala:26)",
    "  Message: 2 was not less than 2",
    "  Location: (FailSuite.scala:25)",
    "  Occurred at table row 1 (zero based, not counting headings), which had values (",
    "    n = 2",
    "  )"
  ).mkString("\n")
}

private object NullMessageFailure {
  val reportedMessage: String = "java.lang.RuntimeException was thrown."
}

private object AnalysisFailure {
  val analysis: String = "Point(y: 2 -> 3)"
  val reportedMessage: String = "Point(1, 2) did not equal Point(1, 3)"
}

private[tools] object TestEventLogEventsSpec {

  val runStarted: String = TestEventLogLine.runStarted(1L, "2026-01-02T03:04:05.678Z")
  val runStartingOfFramework: String = TestEventLogLine.runEvent("RunStarting", """"testCount":0,"configMap":{},""")
  val runCompleted: String = TestEventLogLine.runEvent("RunCompleted")
  val runEndedCompleted: String = TestEventLogLine.runEnded("completed")

  final case class SuiteOfOneTest(suiteName: String, suiteClassName: String, testName: String)

  val throwSuite: SuiteOfOneTest = SuiteOfOneTest("ThrowSuite", "samples.ThrowSuite", "throws")

  def frameworkRunOfOneTest(suite: SuiteOfOneTest, eventsOfTest: (NodePath => String)*): List[String] = {
    val suiteNode = NodePath.topLevel(suite.suiteClassName)
    val testNode = suiteNode.test(suite.testName)
    List(
      runStarted,
      runStartingOfFramework,
      TestEventLogLine.structure(
        TestEventLogLine.topLevelSuite(suite.suiteName, suite.suiteClassName),
        TestEventLogLine.test(testNode, suiteNode, 0, suite.testName, s"- ${suite.testName}")
      ),
      TestEventLogLine.nodeEvent(suiteNode, List(1), "SuiteStarting")
    ) ++ eventsOfTest.map(_(testNode)) ++ List(TestEventLogLine.nodeEvent(suiteNode, List(1), "SuiteCompleted"), runCompleted, runEndedCompleted)
  }

  def frameworkRunOfOneFailedTest(suite: SuiteOfOneTest, testFailedFields: String): List[String] =
    frameworkRunOfOneTest(suite, ofTest("TestStarting"), ofTest("TestFailed", testFailedFields))

  def ofTest(eventName: String, fields: String = ""): NodePath => String =
    test => TestEventLogLine.nodeEvent(test, List(1, 1), eventName, fields)

  def notationOfOneTest(suite: SuiteOfOneTest, eventsOfTest: String*): String = {
    s"""
    run started
    run: RunStarting
    structure
      suite "${suite.suiteName}", class "${suite.suiteClassName}"
        test "${suite.testName}", label "- ${suite.testName}"
    suite "${suite.suiteName}": SuiteStarting
    ${eventsOfTest.map(event => s"test \"${suite.testName}\": $event").mkString("\n    ")}
    suite "${suite.suiteName}": SuiteCompleted
    run: RunCompleted
    run ended completed
    """
  }

  def throwSuiteInNotation(throwableInNotation: String): String =
    notationOfOneTest(throwSuite, "TestStarting", s"TestFailed(message: \"outer\", throwable: $throwableInNotation)")

  def throwSuiteTheDecoderReads(throwableInFormat: String): List[String] =
    frameworkRunOfOneFailedTest(throwSuite, s""""message":"outer","throwable":$throwableInFormat,""")
}

final class TestEventLogEventsDecoderSpec extends AnyWordSpec with Matchers with TestEventLogRuns {

  import TestEventLogEventsSpec.*

  "The decoder, given the lines of an event log whose test failed with a throwable that has a cause and a suppressed throwable, each with a frame" should {
    "yield each throwable with its frame" in {
      val frame = """{"className":"samples.ThrowSuite","methodName":"f","fileName":"ThrowSuite.scala","lineNumber":9,"text":"samples.ThrowSuite.f(ThrowSuite.scala:9)"}"""
      val events = decoded(
        throwSuiteTheDecoderReads(
          s"""{"id":1,"className":"java.lang.IllegalStateException","message":"outer","stackTrace":[$frame],"""
            + s""""cause":{"id":2,"className":"java.io.IOException","message":"inner","stackTrace":[$frame]},"""
            + s""""suppressed":[{"id":3,"className":"java.lang.RuntimeException","message":"closing","stackTrace":[$frame]}]}"""
        )
      )
      val stated = throwSuiteInNotation(
        """java.lang.IllegalStateException "outer" frames ["samples.ThrowSuite.f(ThrowSuite.scala:9)"] """ +
          """suppressing [java.lang.RuntimeException "closing" frames ["samples.ThrowSuite.f(ThrowSuite.scala:9)"]] """ +
          """caused by java.io.IOException "inner" frames ["samples.ThrowSuite.f(ThrowSuite.scala:9)"]"""
      )
      EventLogComparison.mismatchWhenIs(events, built(stated)) shouldBe None
    }
  }

  "The decoder, given the lines of an event log whose TestFailedException gives the failed code's pathname" should {
    "yield the throwable with that pathname in the file name's place" in {
      val failSuite = SuiteOfOneTest("FailSuite", "samples.FailSuite", "t")
      val events = decoded(
        frameworkRunOfOneFailedTest(
          failSuite,
          """"message":"boom","throwable":{"id":1,"className":"org.scalatest.exceptions.TestFailedException","message":"boom","stackDepth":{"fileName":"FailSuite.scala","filePathname":"/work/samples/FailSuite.scala","lineNumber":7}},"""
        )
      )
      EventLogComparison.mismatchWhenIs(
        events,
        built(
          notationOfOneTest(
            failSuite,
            "TestStarting",
            "TestFailed(throwable: org.scalatest.exceptions.TestFailedException \"boom\" at /work/samples/FailSuite.scala:7)"
          )
        )
      ) shouldBe None
    }
  }
}
