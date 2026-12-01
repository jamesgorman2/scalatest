package org.scalatest.tools

import org.scalatest.Filter
import org.scalatest.GivenWhenThen
import org.scalatest.Suite
import org.scalatest.events.Event
import org.scalatest.events.EventLogComparison
import org.scalatest.events.RunAborted
import org.scalatest.events.RunCompleted
import org.scalatest.events.SuiteAborted
import org.scalatest.events.SuiteCompleted
import org.scalatest.events.SuiteStarting
import org.scalatest.events.TestEventLogDecoder
import org.scalatest.events.TestFailed
import org.scalatest.events.TestSucceeded
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class TestEventLogStructureSpec extends AnyFeatureSpec with GivenWhenThen with Matchers with TestEventLogRuns {

  import TestEventLogStructureSpec.*

  private final case class StatedEvents(description: String, holdsInOrder: List[String], mustNotHold: String => Boolean)

  private object StatedEvents {
    val none: StatedEvents = StatedEvents("", Nil, _ => false)
  }

  private def structureThenEvents(structure: StatedStructure, events: StatedEvents): String =
    (structure.inNotation :: events.holdsInOrder).mkString("\n")

  private def structureLinesOf(lines: Seq[String]): Vector[String] =
    lines.toVector.filter(_.contains(""""item":"structure""""))

  private def isEvent(eventName: String)(line: String): Boolean = line.contains(s""""event":"$eventName"""")

  private def isEventOfTest(eventName: String, testName: String)(line: String): Boolean =
    isEvent(eventName)(line) && line.contains(s"""{"test":"$testName"}""")

  private def structureScenarioOfARun(
    scenario: String,
    suite: String,
    run: RunDriver,
    holds: String,
    structure: StatedStructure,
    events: StatedEvents = StatedEvents.none
  ): Unit =
    structureScenarioOfTheGivenRun(scenario, suite, run.launcher, run.arguments, holds, structure, events)(run.eventLogWithTheArgument())

  // Reads the structure that the emitter writes before the suite runs, so the suite is not run.
  private def structureScenarioOfTheStructureRead(
    scenario: String,
    suite: String,
    newSuite: => Suite,
    holds: String,
    structure: StatedStructure,
    launch: Launch = Launch.ByFramework,
    excludedTag: Option[String] = None
  ): Unit = {
    val arguments = excludedTag.toList.flatMap(tag => List("-l", tag))
    structureScenarioOfTheGivenRun(scenario, suite, launch.named, arguments, holds, structure, StatedEvents.none) {
      structureLogOf(newSuite, Filter(None, excludedTag.toSet))
    }
  }

  private def structureScenarioOfTheGivenRun(
    scenario: String,
    suite: String,
    launcher: String,
    arguments: List[String],
    holds: String,
    structure: StatedStructure,
    events: StatedEvents
  )(eventLogWithTheArgument: => Vector[String]): Unit = {
    Scenario(scenario) {
      Given(suite)
      When(s"$launcher runs it with ${("the runner argument" :: arguments).mkString(" and ")}")
      val lines = eventLogWithTheArgument

      Then(s"the event log's one structure holds $holds")
      if (events.description.nonEmpty) {
        And(events.description)
      }
      structureLinesOf(lines) shouldBe Vector(structure.line)
      EventLogComparison.mismatchWhenHoldsInOrder(decoded(lines), built(structureThenEvents(structure, events))) shouldBe None
      lines.filter(events.mustNotHold) shouldBe empty
    }
  }

  private def newSuiteOf(className: String): Suite =
    getClass.getClassLoader.loadClass(className).getDeclaredConstructor().newInstance().asInstanceOf[Suite]

  private val startedTest = """"node":\[[^\n]*\{"test":"([^"]*)"\}\],"executions":\[[0-9,]*\],"event":"TestStarting"""".r

  private def testsInTheOrderTheyStarted(lines: Seq[String]): Vector[String] =
    lines.toVector.flatMap(line => startedTest.findFirstMatchIn(line).map(_.group(1)))

  // A run starts the three tests in declared order with a chance of 1 in 6, so every one of these runs does with a chance below 1 in 10^23.
  private val runsToStartTheTestsOutOfDeclaredOrder = 30

  private def linesOfARunOutOfDeclaredOrder(newSuite: => Suite, declared: Vector[String]): Vector[String] = {
    Iterator
      .continually(eventLogLinesOf(runThroughSuiteRunner(newSuite, withEventLog = true)))
      .take(runsToStartTheTestsOutOfDeclaredOrder)
      .find(lines => testsInTheOrderTheyStarted(lines) != declared)
      .getOrElse(fail(s"each of $runsToStartTheTestsOutOfDeclaredOrder runs started the tests in declared order"))
  }

  private def thrownBy(throwable: Option[Throwable]): String = throwable.fold("nothing")(thrown => s"${thrown.getClass.getName}: ${thrown.getMessage}")

  private def reported(events: Vector[Event]): Vector[String] = {
    events.collect {
      case aborted: SuiteAborted => s"SuiteAborted ${aborted.suiteName}, thrown ${thrownBy(aborted.throwable)}"
      case aborted: RunAborted => s"RunAborted, thrown ${thrownBy(aborted.throwable)}"
      case shown @ (_: SuiteStarting | _: SuiteCompleted | _: TestSucceeded | _: TestFailed | _: RunCompleted) => ReportedEvents.described(shown)
    }
  }

  private final case class RegistrationThatThrows(
    suite: String,
    run: RunDriver,
    reports: Vector[String],
    eventLogIs: String
  )

  private val refSpecScopeThrew =
    "org.scalatest.exceptions.NotAllowedException: java.lang.RuntimeException was thrown inside object `a scope`, construction cannot continue."
  private val pathFunSpecScopeThrew =
    "org.scalatest.exceptions.NotAllowedException: " +
      "java.lang.RuntimeException was thrown inside describe(\"b\"), construction cannot continue: \"boom\""
  private val pathFreeSpecScopeThrew =
    "org.scalatest.exceptions.NotAllowedException: " +
      "java.lang.RuntimeException was thrown inside \"b\" -, construction cannot continue: \"boom\""

  private val suitesWhoseRegistrationThrows = List(
    ("a RefSpec whose scope object throws as it is registered", "ThrowingScopeRefSpec", refSpecScopeThrew),
    ("a PathAnyFunSpec whose second scope throws as it is registered", "ThrowingSecondScopePathFunSpec", pathFunSpecScopeThrew),
    ("a PathAnyFreeSpec whose second scope throws as it is registered", "ThrowingSecondScopePathFreeSpec", pathFreeSpecScopeThrew)
  )

  // Framework asks a top-level suite for its tests as it builds the suite's SuiteStarting, outside the catch that reports SuiteAborted.
  private val registrationsThatThrowFromFrameworkTasks =
    suitesWhoseRegistrationThrows.map((suite, sampleName, thrown) => (suite, "samples." + sampleName, thrown))

  private val registrationsThatThrow =
    suitesWhoseRegistrationThrows.map { (suite, sampleName, thrown) =>
      RegistrationThatThrows(
        suite,
        driverLaunching(Launch.ByRunner, "samples." + sampleName),
        Vector(s"RunAborted, thrown $thrown"),
        "run started\nrun: RunAborted\nrun ended aborted"
      )
    } ++ Launch.values.toList.flatMap { launch =>
      suitesWhoseRegistrationThrows.map { (suite, sampleName, thrown) =>
        RegistrationThatThrows(
          s"a suite nesting $suite, and counting none of its tests",
          driverOf(launch, "samples.Nests" + sampleName),
          Vector(s"SuiteStarting Nests$sampleName", s"SuiteAborted Nests$sampleName, thrown $thrown", "RunCompleted"),
          "run started\nrun: RunStarting"
        )
      }
    }

  private def scopeHoldingTests(scopeText: String, testNamesAndLabels: (String, String)*): NodePath => List[String] = { suite =>
    val scope = suite.scope(scopeText)
    TestEventLogLine.scope(scope, 0, "s", scopeText) ::
      testNamesAndLabels.toList.zip(List("t", "u")).zipWithIndex.map { case (((testName, label), name), position) =>
        TestEventLogLine.test(suite.test(testName), scope, position, name, label)
      }
  }

  private final case class LabelledDeclaration(
    styles: List[String],
    declaration: String,
    sampleNamedAfter: String,
    holds: String,
    nodesInNotation: String,
    nodesInFormat: NodePath => List[String]
  )

  private val oneTest = "test \"t\", label \"- t\""
  private val scopeHoldingOneTest = "scope \"s\", label \"s\"\n  test \"t\", label \"- t\""
  private val featureHoldingScenarioWithIcon = "scope \"s\", label \"Feature: s\"\n  test \"t\", label \"- Scenario: t\""

  private val labelledDeclarations = List(
    LabelledDeclaration(
      List("AnyFunSuite", "AsyncFunSuite", "FixtureAnyFunSuite", "FixtureAsyncFunSuite"),
      """test("t")""",
      "WithTest",
      "test t, labelled '- t'",
      oneTest,
      suite => List(TestEventLogLine.test(suite.test("t"), suite, 0, "t", "- t"))
    ),
    LabelledDeclaration(
      List("AnyPropSpec", "FixtureAnyPropSpec"),
      """property("t")""",
      "WithProperty",
      "test t, labelled '- t'",
      oneTest,
      suite => List(TestEventLogLine.test(suite.test("t"), suite, 0, "t", "- t"))
    ),
    LabelledDeclaration(
      List("AnyFunSpec", "AsyncFunSpec", "FixtureAnyFunSpec", "FixtureAsyncFunSpec", "PathAnyFunSpec"),
      """describe("s") { it("t") }""",
      "WithDescribe",
      "scope s, labelled 's', holding test t, labelled '- t'",
      scopeHoldingOneTest,
      scopeHoldingTests("s", "s t" -> "- t")
    ),
    LabelledDeclaration(
      List("AnyFreeSpec", "AsyncFreeSpec", "FixtureAnyFreeSpec", "FixtureAsyncFreeSpec", "PathAnyFreeSpec"),
      """"s" - { "t" in }""",
      "WithDash",
      "scope s, labelled 's', holding test t, labelled '- t'",
      scopeHoldingOneTest,
      scopeHoldingTests("s", "s t" -> "- t")
    ),
    LabelledDeclaration(
      List("AnyWordSpec", "AsyncWordSpec", "FixtureAnyWordSpec", "FixtureAsyncWordSpec"),
      """"s" when { "u" should { "t" in } }""",
      "WithWhenAndShould",
      "scope s, labelled 's', holding scope u, labelled 'when u', holding test t, labelled '- should t'",
      "scope \"s\", label \"s\"\n  scope \"u\", label \"when u\"\n    test \"t\", label \"- should t\"",
      { suite =>
        val scopeS = suite.scope("s")
        val scopeU = scopeS.scope("u")
        List(
          TestEventLogLine.scope(scopeS, 0, "s", "s"),
          TestEventLogLine.scope(scopeU, 0, "u", "when u"),
          TestEventLogLine.test(suite.test("s when u should t"), scopeU, 0, "t", "- should t")
        )
      }
    ),
    LabelledDeclaration(
      List("AnyWordSpec", "AsyncWordSpec", "FixtureAnyWordSpec", "FixtureAsyncWordSpec"),
      """"s" can { "t" in }""",
      "WithCan",
      "scope s, labelled 's', holding test t, labelled '- can t'",
      "scope \"s\", label \"s\"\n  test \"t\", label \"- can t\"",
      scopeHoldingTests("s", "s can t" -> "- can t")
    ),
    LabelledDeclaration(
      List("AnyWordSpec", "AsyncWordSpec", "FixtureAnyWordSpec", "FixtureAsyncWordSpec"),
      """"s" should { "u" which { "t" in }; "v" that { "t" in }; "w" which provides { "t" in }; "x" that provides { "t" in } }, provides being afterWord("provides")""",
      "WithWhichAndThat",
      "scope s, labelled 's', holding scopes u, v, w and x, labelled 'should u which', 'should v that', " +
        "'should w which provides' and 'should x that provides', each holding test t, labelled '- t'",
      """scope "s", label "s"
        |  scope "u", label "should u which"
        |    test "t", label "- t"
        |  scope "v", label "should v that"
        |    test "t", label "- t"
        |  scope "w", label "should w which provides"
        |    test "t", label "- t"
        |  scope "x", label "should x that provides"
        |    test "t", label "- t"""".stripMargin,
      { suite =>
        val scopeS = suite.scope("s")
        TestEventLogLine.scope(scopeS, 0, "s", "s") ::
          List("u which", "v that", "w which provides", "x that provides").zipWithIndex.flatMap { (text, position) =>
            val scope = scopeS.scope(text)
            List(
              TestEventLogLine.scope(scope, position, text.takeWhile(_ != ' '), s"should $text"),
              TestEventLogLine.test(suite.test(s"s should $text t"), scope, 0, "t", "- t")
            )
          }
      }
    ),
    LabelledDeclaration(
      List("AnyWordSpec", "AsyncWordSpec", "FixtureAnyWordSpec", "FixtureAsyncWordSpec"),
      """"u" which { "t" in }; it should { "x" in }; "v" that { "t" in }; they must { "x" in }; "w" which provides { "t" in }; """ +
        """it can { "x" in }; "y" that provides { "t" in }; they should { "x" in }; "z" should { "t" in }; it must { "x" in }; """ +
        """"q" when { "t" in }; they when { "x" in }, provides being afterWord("provides")""",
      "WithShorthandScopes",
      "two scopes for each of u, v, w, y, z and q, the second named and labelled as the first: labelled 'u which', 'v that', " +
        "'w which provides', 'y that provides', 'z' and 'q', the first holding test t and the second test x",
      """scope "u", label "u which"
        |  test "t", label "- t"
        |scope "u", label "u which"
        |  test "x", label "- should x"
        |scope "v", label "v that"
        |  test "t", label "- t"
        |scope "v", label "v that"
        |  test "x", label "- must x"
        |scope "w", label "w which provides"
        |  test "t", label "- t"
        |scope "w", label "w which provides"
        |  test "x", label "- can x"
        |scope "y", label "y that provides"
        |  test "t", label "- t"
        |scope "y", label "y that provides"
        |  test "x", label "- should x"
        |scope "z", label "z"
        |  test "t", label "- should t"
        |scope "z", label "z"
        |  test "x", label "- must x"
        |scope "q", label "q"
        |  test "t", label "- when t"
        |scope "q", label "q"
        |  test "x", label "- when x"""".stripMargin,
      { suite =>
        // A shorthand scope is registered with the text of the scope before it, so each pair shares a text.
        List(
          ("u which", "t", "should x"),
          ("v that", "t", "must x"),
          ("w which provides", "t", "can x"),
          ("y that provides", "t", "should x"),
          ("z", "should t", "must x"),
          ("q", "when t", "when x")
        ).zipWithIndex.flatMap { case ((text, firstTestText, secondTestText), pair) =>
          val name = text.takeWhile(_ != ' ')
          val first = suite.scope(text)
          val second = suite.scope(text, 1)
          List(
            TestEventLogLine.scope(first, 2 * pair, name, text),
            TestEventLogLine.test(suite.test(s"$text $firstTestText"), first, 0, "t", s"- $firstTestText"),
            TestEventLogLine.scope(second, 2 * pair + 1, name, text),
            TestEventLogLine.test(suite.test(s"$text $secondTestText"), second, 0, "x", s"- $secondTestText")
          )
        }
      }
    ),
    LabelledDeclaration(
      List("AnyFlatSpec", "AsyncFlatSpec", "FixtureAnyFlatSpec"),
      """registerTest("can open a file"); registerIgnoredTest("should close it"), or the async style's registerAsyncTest and registerIgnoredAsyncTest""",
      "WithRegisterTest",
      "test 'can open a file', labelled '- can open a file', and test 'should close it', labelled '- should close it' and marked ignored",
      "test \"can open a file\", label \"- can open a file\"\ntest \"should close it\", label \"- should close it\", ignored",
      suite =>
        List(
          TestEventLogLine.test(suite.test("can open a file"), suite, 0, "can open a file", "- can open a file"),
          TestEventLogLine.ignoredTest(suite.test("should close it"), suite, 1, "should close it", "- should close it")
        )
    ),
    // ScalaTest 3.2.20's FixtureAsyncFlatSpec registers a test given to registerIgnoredAsyncTest as one that runs.
    LabelledDeclaration(
      List("FixtureAsyncFlatSpec"),
      """registerAsyncTest("can open a file"); registerIgnoredAsyncTest("should close it")""",
      "WithRegisterTest",
      "test 'can open a file', labelled '- can open a file', and test 'should close it', labelled '- should close it', which runs",
      "test \"can open a file\", label \"- can open a file\"\ntest \"should close it\", label \"- should close it\"",
      suite =>
        List(
          TestEventLogLine.test(suite.test("can open a file"), suite, 0, "can open a file", "- can open a file"),
          TestEventLogLine.test(suite.test("should close it"), suite, 1, "should close it", "- should close it")
        )
    ),
    LabelledDeclaration(
      List("AnyFlatSpec", "AsyncFlatSpec", "FixtureAnyFlatSpec", "FixtureAsyncFlatSpec"),
      """"s" should "t" in; it must "u" in""",
      "WithSubject",
      "scope s, labelled 's', holding test t, labelled '- should t', and test u, labelled '- must u'",
      "scope \"s\", label \"s\"\n  test \"t\", label \"- should t\"\n  test \"u\", label \"- must u\"",
      scopeHoldingTests("s", "s should t" -> "- should t", "s must u" -> "- must u")
    ),
    LabelledDeclaration(
      List("AnyFlatSpec", "AsyncFlatSpec", "FixtureAnyFlatSpec", "FixtureAsyncFlatSpec"),
      """behavior of "s"; it can "t" in""",
      "WithBehaviorOf",
      "scope s, labelled 's', holding test t, labelled '- can t'",
      "scope \"s\", label \"s\"\n  test \"t\", label \"- can t\"",
      scopeHoldingTests("s", "s can t" -> "- can t")
    ),
    LabelledDeclaration(
      List("AnyFeatureSpec", "FixtureAnyFeatureSpec"),
      """Feature("s") { Scenario("t") }""",
      "WithScenario",
      "scope s, labelled 'Feature: s', holding test t, labelled 'Scenario: t'",
      "scope \"s\", label \"Feature: s\"\n  test \"t\", label \"Scenario: t\"",
      scopeHoldingTests("Feature: s", "Feature: s Scenario: t" -> "Scenario: t")
    ),
    LabelledDeclaration(
      List("AsyncFeatureSpec", "FixtureAsyncFeatureSpec"),
      """Feature("s") { Scenario("t") }""",
      "WithScenario",
      "scope s, labelled 'Feature: s', holding test t, labelled '- Scenario: t'",
      featureHoldingScenarioWithIcon,
      scopeHoldingTests("Feature: s", "Feature: s Scenario: t" -> "- Scenario: t")
    ),
    LabelledDeclaration(
      List("AnyFeatureSpec", "AsyncFeatureSpec", "FixtureAnyFeatureSpec", "FixtureAsyncFeatureSpec"),
      """Feature("s") { ignore("t") }""",
      "WithIgnoredScenario",
      "scope s, labelled 'Feature: s', holding test t, labelled '- Scenario: t' and marked ignored",
      featureHoldingScenarioWithIcon + ", ignored",
      { suite =>
        val scope = suite.scope("Feature: s")
        List(
          TestEventLogLine.scope(scope, 0, "s", "Feature: s"),
          TestEventLogLine.ignoredTest(suite.test("Feature: s Scenario: t"), scope, 0, "t", "- Scenario: t")
        )
      }
    ),
    LabelledDeclaration(
      List("RefSpec"),
      "object `s v` { def `t u`: Unit = () }",
      "WithObject",
      "scope 's v', labelled 's v', holding test 't u', labelled '- t u'",
      "scope \"s v\", label \"s v\"\n  test \"t u\", label \"- t u\"",
      { suite =>
        val scope = suite.scope("s v")
        List(TestEventLogLine.scope(scope, 0, "s v", "s v"), TestEventLogLine.test(suite.test("s v t u"), scope, 0, "t u", "- t u"))
      }
    )
  )

  Feature("Each suite's structure") {

    Launch.values.foreach { launch =>
      Scenario(s"A suite ${launch.named} runs has its structure in the event log when it starts to run") {
        thisProcess
        Given("a suite whose one test passes only where the event log held the suite's structure when the suite started to run")
        TemporaryEventLog.in { eventLogFile =>
          When(s"${launch.named} runs it with the runner argument")
          val events =
            eventsReportedWhenLaunched(launch, "samples.ReadsItsStructureSuite", List(s"-DeventLog=$eventLogFile") ++ runnerArgument(eventLogFile))

          Then("the run's reporters are told that the suite started, that its test succeeded and that it completed")
          reported(events) shouldBe Vector(
            "SuiteStarting ReadsItsStructureSuite",
            "TestSucceeded reads its structure",
            "SuiteCompleted ReadsItsStructureSuite",
            "RunCompleted"
          )

          And("the event log holds the suite's structure")
          EventLogComparison.mismatchWhenHoldsInOrder(
            eventLogOf(eventLogFile),
            built(
              """
              structure
                suite "ReadsItsStructureSuite", class "samples.ReadsItsStructureSuite"
                  test "reads its structure", label "- reads its structure"
              """
            )
          ) shouldBe None
        }
      }
    }

    List("sequentially" -> Nil, "in parallel" -> List("-P2")).foreach { (how, parallelArguments) =>
      Scenario(s"A suite the command-line runner discovers and runs $how is a top-level suite") {
        thisProcess
        TemporaryEventLog.in { eventLogFile =>
          Given("a runpath holding one suite, whose one test succeeds")
          withRunpathOfOneSuite(eventLogFile.resolveSibling("runpath")) { runpath =>
            When(s"the command-line runner discovers and runs the runpath's suites $how, with the runner argument")
            runnerRun(List("-R", runpath) ++ parallelArguments ++ runnerArgument(eventLogFile))

            Then("the event log's one structure is the discovered suite's, with no parent, after the discovery suite's SuiteStarting")
            And("no structure holds the discovery suite, whose events are assigned to the run")
            And("the discovered suite's events follow its structure")
            EventLogComparison.mismatchWhenIs(
              eventLogOf(eventLogFile),
              built(
                """
                run started
                run: DiscoveryStarting
                run: DiscoveryCompleted
                run: RunStarting(testCount: 1)
                run: SuiteStarting
                structure
                  suite "OneTestSpec", class "samples.discovered.OneTestSpec"
                    test "succeeds", label "- succeeds"
                suite "OneTestSpec": SuiteStarting
                test "succeeds": TestStarting
                test "succeeds": TestSucceeded
                suite "OneTestSpec": SuiteCompleted
                run: SuiteCompleted
                run: RunCompleted
                run ended completed
                """
              )
            ) shouldBe None
          }
        }
      }
    }

    registrationsThatThrowFromFrameworkTasks.foreach { (suite, suiteClassName, thrown) =>
      Scenario(s"A build tool runs $suite") {
        Given(suite)
        When("a build tool runs it without the runner argument")
        val runWithoutTheArgument = runByScalaTestRunnerWhoseTaskMayThrow(suiteClassName, withEventLog = false)

        Then("the suite's task throws what the registration threw")
        thrownBy(runWithoutTheArgument.thrownByTask) shouldBe thrown

        When("a build tool runs it with the runner argument")
        val runWithTheArgument = runByScalaTestRunnerWhoseTaskMayThrow(suiteClassName, withEventLog = true)

        Then("the suite's task throws the same")
        thrownBy(runWithTheArgument.thrownByTask) shouldBe thrown

        And("the event log holds no structure")
        EventLogComparison.mismatchWhenIs(
          decoded(eventLogLinesOf(runWithTheArgument)),
          built("run started\nrun: RunStarting\nrun: RunCompleted\nrun ended completed")
        ) shouldBe None
      }
    }

    registrationsThatThrow.foreach { registration =>
      Scenario(s"${registration.run.launcher.capitalize} runs ${registration.suite}") {
        Given(registration.suite)
        When(s"${registration.run.launcher} runs it without the runner argument")
        val reportedWithoutTheArgument = reported(registration.run.reportedWithoutTheArgument())

        Then(ReportersAreTold.inOrderAmongOthers(registration.reports))
        reportedWithoutTheArgument shouldBe registration.reports

        When(s"${registration.run.launcher} runs it with the runner argument")
        val lines = registration.run.eventLogWithTheArgument()

        Then("the event log holds no structure of the suite")
        EventLogComparison.mismatchWhenIs(decoded(lines), built(registration.eventLogIs)) shouldBe None
      }
    }

    structureScenarioOfTheStructureRead(
      "A suite that nests suites",
      "a suite with no tests that nests two suites, each with one test",
      new samples.OuterSuites,
      "the suite, and under it each nested suite in the order nested, holding its test",
      StatedStructure(
        "OuterSuites",
        "samples.OuterSuites",
        """suite "Inner1Suite", class "samples.Inner1Suite"
          |  test "inner one", label "- inner one"
          |suite "Inner2Suite", class "samples.Inner2Suite"
          |  test "inner two", label "- inner two"""".stripMargin,
        { suite =>
          val inner1 = suite.suite("samples.Inner1Suite")
          val inner2 = suite.suite("samples.Inner2Suite")
          List(
            TestEventLogLine.nestedSuite(inner1, 0, "Inner1Suite", "samples.Inner1Suite"),
            TestEventLogLine.test(inner1.test("inner one"), inner1, 0, "inner one", "- inner one"),
            TestEventLogLine.nestedSuite(inner2, 1, "Inner2Suite", "samples.Inner2Suite"),
            TestEventLogLine.test(inner2.test("inner two"), inner2, 0, "inner two", "- inner two")
          )
        }
      ),
      Launch.ByRunner
    )

    structureScenarioOfARun(
      "A suite with a tag excluded and a test ignored",
      "a suite declaring tests fast, slow and later, of which slow is tagged samples.Slow and later is ignored",
      driverRunningThroughSuiteRunner(new samples.FilteredSuite, excludedTag = Some("samples.Slow")),
      "fast, and later marked ignored, and not slow",
      StatedStructure(
        "FilteredSuite",
        "samples.FilteredSuite",
        "test \"fast\", label \"- fast\"\ntest \"later\", label \"- later\", ignored",
        suite =>
          List(TestEventLogLine.test(suite.test("fast"), suite, 0, "fast", "- fast"), TestEventLogLine.ignoredTest(suite.test("later"), suite, 1, "later", "- later"))
      ),
      events = StatedEvents("the event log holds `test \"later\": TestIgnored`, and no event is assigned to `slow`", List("test \"later\": TestIgnored"), _.contains("""{"test":"slow"}"""))
    )

    Scenario("A suite whose tests run in random order") {
      Given("a suite mixing in RandomTestOrder that registers tests a, b and c in that order")
      When("a build tool runs it with the runner argument, and again until its tests start in another order")
      val lines = linesOfARunOutOfDeclaredOrder(new samples.ShuffledSuite, Vector("a", "b", "c"))

      Then("the event log's one structure holds a, b and c in that order, though the tests ran in another")
      testsInTheOrderTheyStarted(lines).sorted shouldBe Vector("a", "b", "c")
      structureLinesOf(lines) shouldBe Vector(shuffledSuite.line)
      EventLogComparison.mismatchWhenHoldsInOrder(decoded(lines), built(structureThenEvents(shuffledSuite, StatedEvents.none))) shouldBe None
    }

    structureScenarioOfTheStructureRead(
      "A suite with no registration tree",
      "a Suite that overrides testNames as b, a and c, tags c with samples.Slow, and overrides runTest",
      new samples.PlainSuite,
      "b, then a, each labelled with its name after '- ', and not c",
      StatedStructure(
        "PlainSuite",
        "samples.PlainSuite",
        "test \"b\", label \"- b\"\ntest \"a\", label \"- a\"",
        suite => List(TestEventLogLine.test(suite.test("b"), suite, 0, "b", "- b"), TestEventLogLine.test(suite.test("a"), suite, 1, "a", "- a"))
      ),
      excludedTag = Some("samples.Slow")
    )
  }

  Feature("Tests marked ignored") {

    structureScenarioOfARun(
      "Every test of a suite annotated @Ignore",
      "an AnyFunSuite annotated @Ignore, declaring tests a and b",
      driverRunningThroughSuiteRunner(new samples.ShelvedSuite),
      "a and b, each marked ignored",
      StatedStructure(
        "ShelvedSuite",
        "samples.ShelvedSuite",
        "test \"a\", label \"- a\", ignored\ntest \"b\", label \"- b\", ignored",
        suite => List(TestEventLogLine.ignoredTest(suite.test("a"), suite, 0, "a", "- a"), TestEventLogLine.ignoredTest(suite.test("b"), suite, 1, "b", "- b"))
      ),
      events = StatedEvents(
        "the event log holds the TestIgnored of a and of b, and no TestStarting",
        List("test \"a\": TestIgnored", "test \"b\": TestIgnored"),
        isEvent("TestStarting")
      )
    )

    structureScenarioOfARun(
      "A test tagged org.scalatest.Ignore in a suite with no registration tree",
      "a Suite that overrides testNames as b, a and c, tags a with org.scalatest.Ignore, and overrides runTest",
      driverRunningThroughSuiteRunner(new samples.IgnoringPlainSuite),
      "b, then a marked ignored, then c",
      StatedStructure(
        "IgnoringPlainSuite",
        "samples.IgnoringPlainSuite",
        "test \"b\", label \"- b\"\ntest \"a\", label \"- a\", ignored\ntest \"c\", label \"- c\"",
        suite =>
          List(
            TestEventLogLine.test(suite.test("b"), suite, 0, "b", "- b"),
            TestEventLogLine.ignoredTest(suite.test("a"), suite, 1, "a", "- a"),
            TestEventLogLine.test(suite.test("c"), suite, 2, "c", "- c")
          )
      ),
      events = StatedEvents("the event log holds the TestIgnored of a, and no TestStarting of a", List("test \"a\": TestIgnored"), isEventOfTest("TestStarting", "a"))
    )

    structureScenarioOfARun(
      "An ignored test that the filter drops is not in the structure",
      "an AnyFunSuite declaring tests fast and later, of which later is declared with ignore and tagged samples.Slow",
      driverRunningThroughSuiteRunner(new samples.IgnoredAndExcludedSuite, excludedTag = Some("samples.Slow")),
      "fast alone",
      StatedStructure(
        "IgnoredAndExcludedSuite",
        "samples.IgnoredAndExcludedSuite",
        "test \"fast\", label \"- fast\"",
        suite => List(TestEventLogLine.test(suite.test("fast"), suite, 0, "fast", "- fast"))
      ),
      events = StatedEvents("the event log holds no TestIgnored", Nil, isEvent("TestIgnored"))
    )
  }

  Feature("Labels") {

    for (declared <- labelledDeclarations; style <- declared.styles) {
      val sampleClassName = "samples.labels." + style + declared.sampleNamedAfter
      structureScenarioOfTheStructureRead(
        s"${style} declaring ${declared.declaration}",
        s"a suite of ${style}, declaring ${declared.declaration}",
        newSuiteOf(sampleClassName),
        s"below the suite, ${declared.holds}",
        StatedStructure(
          style + declared.sampleNamedAfter,
          sampleClassName,
          declared.nodesInNotation,
          declared.nodesInFormat
        )
      )
    }
  }

  Feature("A suite's class name") {

    structureScenarioOfTheGivenRun(
      "A suite's constructor throws",
      "a suite class whose constructor throws",
      Launch.ByFramework.named,
      Nil,
      "the suite alone, with the class that failed to construct",
      StatedStructure("ThrowingConstructorSpec", "samples.ThrowingConstructorSpec", "", _ => Nil),
      StatedEvents.none
    )(eventLogLinesOf(runByScalaTestRunner(List("samples.ThrowingConstructorSpec"), withEventLog = true)))
  }
}

private[tools] object TestEventLogStructureSpec {

  final case class StatedStructure(
    suiteName: String,
    suiteClassName: String,
    nodesInNotation: String,
    nodesInFormat: NodePath => List[String]
  ) {

    def inNotation: String =
      ("structure" :: s"""  suite "$suiteName", class "$suiteClassName"""" :: nodesInNotation.linesIterator.map("    " + _).toList).mkString("\n")

    def line: String = TestEventLogLine.structure((TestEventLogLine.topLevelSuite(suiteName, suiteClassName) :: nodesInFormat(NodePath.topLevel(suiteClassName)))*)
  }

  val shuffledSuite: StatedStructure = StatedStructure(
    "ShuffledSuite",
    "samples.ShuffledSuite",
    "test \"a\", label \"- a\"\ntest \"b\", label \"- b\"\ntest \"c\", label \"- c\"",
    suite => List("a", "b", "c").zipWithIndex.map((name, position) => TestEventLogLine.test(suite.test(name), suite, position, name, s"- $name"))
  )
}

final class TestEventLogStructureDecoderSpec extends AnyWordSpec with Matchers with TestEventLogRuns {

  import TestEventLogStructureSpec.*

  "The decoder, given the line of the structure of a suite whose tests run in random order" should {
    "yield a structure that holds a, b and c in that order, whatever order the tests ran in" in {
      val event = TestEventLogDecoder.decode(shuffledSuite.line)
      EventLogComparison.mismatchWhenIs(Seq(event), built(shuffledSuite.inNotation)) shouldBe None
    }
  }
}
