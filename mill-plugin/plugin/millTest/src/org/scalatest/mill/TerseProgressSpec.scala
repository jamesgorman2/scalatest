package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.tools.AnsiColor
import org.scalatest.tools.AnsiGreen
import org.scalatest.tools.AnsiRed
import org.scalatest.tools.AnsiYellow

final class TerseProgressSpec extends AnyFeatureSpec with GivenWhenThen with GherkinKeywords with should.Matchers with ProgressOutputFixture {

  /**
   * @param modules the selected modules, of which `core` is one
   * @param before  brings the build from the end of its checks to the moment before the event
   */
  private final case class Event(
      description: String,
      modules: Seq[InMemoryTestModule],
      before: InMemoryBuild => Unit,
      happenIn: InMemoryBuild => Unit,
      arguments: Seq[String] = Nil
  )

  private final case class Result(event: Event, character: String, colour: String, ansiColour: AnsiColor)

  private val twoTests: InMemoryTestClass = InMemoryTestClass.withNumberedTests(TestClassName("samples.LedgerSuite"), testCount = 2)

  private val coreWithTwoTests: InMemoryTestModule = moduleWithTestClasses(core, twoTests)

  private val results: Seq[Result] = Seq(
    Result(eventInSuite("a test succeeds")(succeedNextTests(_, 1)), ".", "green", AnsiGreen),
    Result(eventInSuite("a test fails")(worker => worker.fail(worker.startNextTest())), "F", "red", AnsiRed),
    Result(eventInSuite("a test is canceled")(worker => worker.cancel(worker.startNextTest())), "C", "yellow", AnsiYellow),
    Result(eventInSuite("a test is ignored", twoTests.copy(ignoredTests = Set(TestName("test 1"))))(_.ignoreNextTest()), "I", "yellow", AnsiYellow),
    Result(eventInSuite("a test is pending")(worker => worker.pend(worker.startNextTest())), "P", "yellow", AnsiYellow),
    // ScalaTest reports a suite whose constructor throws as a suite without tests, which starts and then aborts.
    Result(eventInSuite("the constructor of a suite throws", twoTests.copy(tests = Nil))(_.abortTestClass()), "A", "red", AnsiRed),
    Result(
      Event(
        "a test worker dies while no suite is running",
        Seq(coreWithTwoTests),
        before = _.launchTestWorkers(core).head.start(),
        happenIn = workerOfCore(_).die()
      ),
      "R",
      "red",
      AnsiRed
    ),
    Result(
      Event(
        "the last module ends after another failed to compile",
        Seq(coreWithTwoTests, moduleWithTests(app, testCount = 1)),
        before = build => {
          build.fail(build.selectedModule(app).compile, "Compilation failed")
          build.startFirstTestClass(core).finishTestClass()
        },
        happenIn = _.finish()
      ),
      "M",
      "red",
      AnsiRed
    )
  )

  private val eventsWithoutCharacter: Seq[Event] = Seq(
    Event(
      "a suite ends after one of its tests failed",
      Seq(coreWithTwoTests),
      before = failOneOfTwoTests,
      happenIn = workerOfCore(_).completeTestClass()
    ),
    Event(
      "a module ends whose only failure is a failed test",
      Seq(coreWithTwoTests),
      before = build => {
        failOneOfTwoTests(build)
        workerOfCore(build).completeTestClass()
      },
      happenIn = _.finish()
    ),
    Event(
      "a halt on failure keeps a waiting test class from starting",
      Seq(moduleWithTestClasses(core, twoTests, InMemoryTestClass.withOneTest(TestClassName("samples.StatementSuite")))),
      before = _.failFirstTest(core),
      happenIn = workerOfCore(_).runToEnd(),
      arguments = Seq("--halt-on-failure")
    )
  )

  private def eventInSuite(description: String, suite: InMemoryTestClass = twoTests)(happenIn: InMemoryTestWorker => Unit): Event =
    Event(
      description,
      Seq(moduleWithTestClasses(core, suite)),
      before = _.startFirstTestClass(core),
      happenIn = build => happenIn(workerOfCore(build))
    )

  private def workerOfCore(build: InMemoryBuild): InMemoryTestWorker = build.selectedModule(core).testWorkers.head

  private def failOneOfTwoTests(build: InMemoryBuild): Unit = {
    build.failFirstTest(core)
    succeedNextTests(workerOfCore(build), 1)
  }

  /** Runs `scalatest/test` on the modules until their checks have run. */
  private def withCheckedModules(modules: Seq[InMemoryTestModule], arguments: Seq[String] = Nil, reporter: String = "Pt")(
      test: InMemoryBuild => Unit
  ): Unit =
    InMemoryBuild.within(modules*) { build =>
      build.startScalatestTest(modules.map(_.name.value) ++ Seq(s"-f$reporter", terseFilePath.toString) ++ arguments*)
      build.runChecks()
      test(build)
    }

  private def charactersIn(build: InMemoryBuild): String = HumanReadableLines.withoutColour(build.textOf(terseFilePath))

  /** Returns the text, with its colour, that `step` and the tick after it add to the terse file. */
  private def textGainedDuring(build: InMemoryBuild)(step: => Unit): String = {
    advanceToNextTick(build)
    val earlierText = build.textOf(terseFilePath)
    step
    advanceToNextTick(build)
    build.textOf(terseFilePath).drop(earlierText.length)
  }

  private def textGainedFrom(event: Event)(build: InMemoryBuild): String = {
    Given("Priya is running the tests with terse progress")
    event.before(build)

    textGainedDuring(build) {
      When(event.description)
      event.happenIn(build)
    }
  }

  private def withFourResults(reporter: String)(test: InMemoryBuild => Unit): Unit =
    withCheckedModules(Seq(moduleWithTests(core, testCount = 4)), reporter = reporter)(test)

  private def theFileHoldsFourResults(keyword: String => Unit, file: String, build: InMemoryBuild): Unit = {
    keyword(s"$file holds `..F.`")
    val worker = build.startFirstTestClass(core)
    succeedNextTests(worker, 2)
    worker.fail(worker.startNextTest())
    succeedNextTests(worker, 1)
    advanceToNextTick(build)
  }

  private def whenTheLastModuleEnds(build: InMemoryBuild): Unit = {
    When("the last module ends")
    build.finish()
  }

  Feature("Terse progress") {

    Rule("A terse file gains one character for each result") {

      results.foreach { result =>
        Scenario(s"A result adds its character: ${ result.event.description }") {
          withCheckedModules(result.event.modules, result.event.arguments) { build =>
            val gained = textGainedFrom(result.event)(build)

            Then(s"the terse file should gain only `${ result.character }`")
            HumanReadableLines.withoutColour(gained) shouldBe result.character

            And(s"the character should be ${ result.colour }")
            gained should startWith(result.ansiColour.code)
          }
        }
      }

      Scenario("Characters do not wait for an interval") {
        withCheckedModules(Seq(moduleWithTests(core, testCount = 3))) { build =>
          Given("Priya is running the tests with terse progress")
          val worker = build.startFirstTestClass(core)

          When("3 tests succeed within one second")
          (1 to 3).foreach { _ =>
            succeedNextTests(worker, 1)
            advanceToNextTick(build)
          }

          Then("the terse file should gain `...` within that second")
          charactersIn(build) shouldBe "..."
        }
      }

      Scenario("A test worker that dies adds a character for each running suite before the character of its run") {
        val ledgerSuite =
          InMemoryTestClass(
            TestClassName("samples.LedgerSuite"),
            tests = Nil,
            nestedSuites = Seq(NestedSuite("samples.AuditSuite", tests = Seq("audits the ledger")))
          )
        withCheckedModules(Seq(moduleWithTestClasses(core, ledgerSuite))) { build =>
          Given("a test worker is running `LedgerSuite`")
          val worker = build.startFirstTestClass(core)

          And("the nested suite `AuditSuite` of `LedgerSuite` is running")
          worker.startNextNestedSuite()

          val gained = textGainedDuring(build) {
            When("the test worker dies")
            worker.die()
          }

          Then("the terse file should gain only `AAR`")
          HumanReadableLines.withoutColour(gained) shouldBe "AAR"
        }
      }

      eventsWithoutCharacter.foreach { event =>
        Scenario(s"An event that is not a result of its own does not add a character: ${ event.description }") {
          withCheckedModules(event.modules, event.arguments) { build =>
            val gained = textGainedFrom(event)(build)

            Then("the terse file should not gain a character")
            gained shouldBe empty
          }
        }
      }

      Scenario("A terse file does not hold the discovery message") {
        givenUnknownTestClasses(Terminal.withTickerOff) { build =>
          When("Priya runs the tests with terse progress")
          build.startScalatestTest(core.value, app.value, "-fPt", terseFilePath.toString)

          Then("the terse file should stay empty until the first result")
          build.textOf(terseFilePath) shouldBe empty
          build.runChecks()
          val worker = build.startFirstTestClass(core)
          advanceToNextTick(build)
          build.textOf(terseFilePath) shouldBe empty
          succeedNextTests(worker, 1)
          advanceToNextTick(build)
          build.textOf(terseFilePath) should not be empty
        }
      }
    }

    Rule("A terse file does not hold counts of its own") {

      Scenario("Terse progress alone ends with the last result") {
        withFourResults(reporter = "Pt") { build =>
          theFileHoldsFourResults(Given, "the terse file", build)

          whenTheLastModuleEnds(build)

          Then("the terse file should hold only `..F.`")
          charactersIn(build) shouldBe "..F."
        }
      }

      Seq(noTestMatches, moduleCannotBeRun).foreach { evaluation =>
        Scenario(s"A terse file stays empty when no tests run at all: ${ evaluation.reason }") {
          InMemoryBuild.within(evaluation.modules*) { build =>
            Given("Priya is running the tests with terse progress")
            startEvaluationWithoutTests(build, evaluation, Seq("-fPt", terseFilePath.toString))

            whenScalatestTestEndsWithoutTests(build, evaluation)

            Then("the terse file should be empty")
            build.textOf(terseFilePath) shouldBe empty
          }
        }
      }

      Scenario("Human-readable output starts on a new line after the characters") {
        withFourResults(reporter = "HPt") { build =>
          Given("Priya is running the tests with terse progress and human-readable output in one file")
          theFileHoldsFourResults(And, "the file", build)

          whenTheLastModuleEnds(build)

          val lines = HumanReadableLines.withoutColourOrIndent(build.linesOf(terseFilePath))
          Then("the first line of the file should be `..F.`")
          lines.head shouldBe "..F."

          And("the human-readable output should start on the second line")
          lines(1) shouldBe "[core.test]"
        }
      }
    }
  }
}
