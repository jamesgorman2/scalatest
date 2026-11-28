package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.HumanReadable

@HumanReadable
final class TestCommandFilteringCharactersSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SharedFixtureBuilds {

  private val testsTxt: os.SubPath = os.sub / "tests.txt"

  private val queueTestSamples: os.SubPath = os.sub / "queue" / "test" / "src" / "samples"

  private val sharedStackSpecBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.filtering,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.fixtureFiles(os.sub / "core", os.sub / "queue"))
        .and(WorkspaceReset.nothingAt(testsTxt))
    )(_ => ())

  private val escapeSequence = "\u001b\\[[0-9;]*[A-Za-z]".r

  private val indentationOfOneLevel: String = "  "

  private val stackSpecFile: String = "StackSpec.scala"

  private val aSetLine: String = """  describe("A set") {"""

  private val aHeapLine: String = """  describe("A heap") {"""

  private val whenEmptyLine: String = """    describe("when empty") {"""

  private def givenStackSpec(): Unit =
    Given(
      "core.test holds StackSpec, an AnyFunSpec whose scope A stack holds pushes, which sends the note pushed, then succeeds; " +
        "pops, which sends the info checked, the markup popped and the note noted, then fails; peeks, which is ignored; " +
        "and clears, which is pending; and whose scope when empty, in the scope A set, holds has size 0, which succeeds"
    )

  private def addScopeToStackSpec(build: FixtureBuild, scopeLines: String*): Unit =
    build.replaceInSample(stackSpecFile, aSetLine, (scopeLines :+ "" :+ aSetLine).mkString("\n"))

  private def andStackSpecAlsoHoldsThePendingScopeAQueue(build: FixtureBuild): Unit = {
    And("StackSpec also holds the scope A queue, which is pending and holds no test")
    addScopeToStackSpec(build, """  describe("A queue") {""", "    pending", "  }")
  }

  private def andStackSpecAlsoHoldsThePendingScopeAHeapHolding(build: FixtureBuild, testDescription: String, testLine: String): Unit = {
    And(s"StackSpec also holds the scope A heap, which is pending and holds only the test $testDescription")
    addScopeToStackSpec(build, aHeapLine, s"    $testLine", "    pending", "  }")
  }

  private def andAHeapSendsTheInfoHeaped(build: FixtureBuild): Unit = {
    And("StackSpec's scope A heap sends the info heaped outside its test")
    build.replaceInSample(stackSpecFile, aHeapLine, Seq(aHeapLine, """    info("heaped")""").mkString("\n"))
  }

  private def andWhenEmptySendsTheInfoBuilt(build: FixtureBuild): Unit = {
    And("StackSpec's scope when empty sends the info built outside its test")
    build.replaceInSample(stackSpecFile, whenEmptyLine, Seq(whenEmptyLine, """      info("built")""").mkString("\n"))
  }

  private def whenInvokedWith(build: FixtureBuild, arguments: String*): TestCommandResult = {
    When(s"mill scalatest/test ${arguments.mkString(" ")} is invoked")
    build.runTestCommand(arguments*)
  }

  private def humanReadableLines(result: TestCommandResult): Seq[String] = (result.treeLines ++ result.summaryLine).map(_.trim)

  private def stdoutShouldHoldTheLine(keyword: String => Unit, result: TestCommandResult, line: String): Unit = {
    keyword(s"the human-readable output on stdout should hold the line $line")
    withClue(result.debugString) {
      humanReadableLines(result) should contain(line)
    }
  }

  private def stdoutShouldHoldNoLine(keyword: String => Unit, result: TestCommandResult, line: String): Unit = {
    keyword(s"the human-readable output on stdout should hold no line $line")
    withClue(result.debugString) {
      // Without the module's line, stdout holds no human-readable output, and so trivially no line.
      humanReadableLines(result) should contain("[core.test]")
      humanReadableLines(result) should not contain line
    }
  }

  private def andTheLineShouldAppearOneLevelUnder(result: TestCommandResult, line: String, headerLine: String): Unit = {
    And(s"the line $line should appear under the line $headerLine, indented one level deeper")
    withClue(result.debugString) {
      result.subtreeOf(headerLine).drop(1) should contain(indentationOfOneLevel + line)
    }
  }

  Feature("Filtering characters") {

    val filteringCharactersAndTheLineEachOmits = Seq(
      "c" -> "- pushes",
      "x" -> "- peeks !!! IGNORED !!!",
      "e" -> "- clears (pending)",
      "o" -> "[info] checked",
      "m" -> "[markup] popped"
    )

    for ((character, line) <- filteringCharactersAndTheLineEachOmits) {
      Scenario(s"The filtering character $character omits the line $line") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          val result = whenInvokedWith(build, "core.test", s"-oH$character")

          stdoutShouldHoldNoLine(Then, result, line)
          stdoutShouldHoldTheLine(And, result, "- pops *** FAILED ***")
        }
      }
    }

    Scenario("The filtering character r omits a pending scope") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andStackSpecAlsoHoldsThePendingScopeAQueue(build)
        val result = whenInvokedWith(build, "core.test", "-oHr")

        stdoutShouldHoldNoLine(Then, result, "A queue (pending)")
        stdoutShouldHoldTheLine(And, result, "- pops *** FAILED ***")
      }
    }

    Scenario("Without a filtering character, every line is shown") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andStackSpecAlsoHoldsThePendingScopeAQueue(build)
        val result = whenInvokedWith(build, "core.test", "-oH")

        val everyLine = Seq("- pushes", "- peeks !!! IGNORED !!!", "- clears (pending)", "[info] checked", "[markup] popped", "A queue (pending)")
        Then(s"the human-readable output on stdout should hold each of these lines: ${everyLine.mkString(", ")}")
        withClue(result.debugString) {
          humanReadableLines(result) should contain allElementsOf everyLine
        }
      }
    }

    Scenario("The filtering character o keeps a note") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHo")

        stdoutShouldHoldTheLine(Then, result, "[note] noted")
      }
    }

    Scenario("Two filtering characters on one argument each omit their lines") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHcx")

        stdoutShouldHoldNoLine(Then, result, "- pushes")
        stdoutShouldHoldNoLine(And, result, "- peeks !!! IGNORED !!!")
      }
    }

    Scenario("Under c, each succeeded execution of a test is omitted") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        And("core.test also holds the suite RetrySpec, an AnyFunSpec whose test retries is executed twice in one execution of the suite, failing first and succeeding second")
        build.addSuites("RetrySpec")
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldTheLine(Then, result, "- retries *** FAILED ***")
        stdoutShouldHoldNoLine(And, result, "- retries")
      }
    }

    Scenario("Under c, the note pushed attached to the omitted test pushes is omitted") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldNoLine(Then, result, "[note] pushed")
      }
    }

    Scenario("Under c, the info built attached to the omitted scope when empty is omitted") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andWhenEmptySendsTheInfoBuilt(build)
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldNoLine(Then, result, "[info] built")
      }
    }

    Scenario("Under c, the info checked attached to the kept test pops is kept") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldTheLine(Then, result, "[info] checked")
      }
    }

    Scenario("Under r, the info attached to a pending scope kept as a header is omitted") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andStackSpecAlsoHoldsThePendingScopeAHeapHolding(build, "shrinks, which fails", """it("shrinks") { fail("the heap is empty") }""")
        andAHeapSendsTheInfoHeaped(build)
        val result = whenInvokedWith(build, "core.test", "-oHr")

        stdoutShouldHoldNoLine(Then, result, "[info] heaped")
      }
    }

    Scenario("Under r, a pending scope holding a failed test keeps its line above that test") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andStackSpecAlsoHoldsThePendingScopeAHeapHolding(build, "shrinks, which fails", """it("shrinks") { fail("the heap is empty") }""")
        val result = whenInvokedWith(build, "core.test", "-oHr")

        stdoutShouldHoldTheLine(Then, result, "A heap (pending)")
        andTheLineShouldAppearOneLevelUnder(result, "- shrinks *** FAILED ***", "A heap (pending)")
      }
    }

    Scenario("Under c, a succeeded test that runs a suite keeps its line above that suite") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        And("core.test also holds the suite OuterSpec, an AnyFunSpec whose test delegates runs the suite InnerSuite, then succeeds")
        build.addSuites("OuterSpec", "InnerSuite")
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldTheLine(Then, result, "- delegates")
        andTheLineShouldAppearOneLevelUnder(result, "InnerSuite:", "- delegates")
      }
    }

    Scenario("Under rx, a pending scope whose only test is ignored is omitted") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andStackSpecAlsoHoldsThePendingScopeAHeapHolding(build, "skips, which is ignored", """ignore("skips") {}""")
        val result = whenInvokedWith(build, "core.test", "-oHrx")

        stdoutShouldHoldNoLine(Then, result, "A heap (pending)")
      }
    }

    Scenario("Nested scopes whose one test succeeded are omitted under c") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldNoLine(Then, result, "A set")
        stdoutShouldHoldNoLine(And, result, "when empty")
      }
    }

    Scenario("A scope with a test left after c is kept") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldTheLine(Then, result, "A stack")
      }
    }

    Scenario("Under c, a scope whose only test succeeded is omitted though it holds a message") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andWhenEmptySendsTheInfoBuilt(build)
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldNoLine(Then, result, "when empty")
      }
    }

    Scenario("Under c, a pending scope whose one test succeeded is omitted") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andStackSpecAlsoHoldsThePendingScopeAHeapHolding(build, "grows, which succeeds", """it("grows") {}""")
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldNoLine(Then, result, "A heap (pending)")
      }
    }

    Scenario("Under c, a scope with no children is kept") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        andStackSpecAlsoHoldsThePendingScopeAQueue(build)
        val result = whenInvokedWith(build, "core.test", "-oHc")

        stdoutShouldHoldTheLine(Then, result, "A queue (pending)")
      }
    }

    val linesOfNodesFilteringNeverOmits = Seq("[queue.test]", "Run 1:", "QueueSpec:")

    for (line <- linesOfNodesFilteringNeverOmits) {
      Scenario(s"Under c, the line $line of a node holding only succeeded tests is kept") {
        sharedStackSpecBuild.use { build =>
          givenStackSpec()
          And(
            "the build also has the JVM test module queue.test, which tests with com.edc::scalatest at that release and holds only the suite QueueSpec, " +
              "an AnyFunSpec whose one test enqueues requests that the run stop, then succeeds"
          )
          build.appendToBuild(Seq("object queue extends SampleModule {", "  object test extends SampleTests", "}").mkString("\n"))
          os.copy(build.workspace / "suites" / "QueueSpec.scala", build.workspace / queueTestSamples / "QueueSpec.scala", createFolders = true)
          val result = whenInvokedWith(build, "core.test", "queue.test", "-oHc")

          stdoutShouldHoldTheLine(Then, result, line)
        }
      }
    }

    Scenario("The summary line under c still counts the succeeded tests") {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHc")

        Then("the summary line on stdout should count 2 succeeded tests")
        withClue(result.debugString) {
          result.summaryLine.map(_.contains("succeeded 2,")) shouldBe Some(true)
        }
      }
    }

    Scenario("c on -oH leaves the file's succeeded tests", AreaTag.Json) {
      sharedStackSpecBuild.use { build =>
        givenStackSpec()
        val result = whenInvokedWith(build, "core.test", "-oHc", "-fH", testsTxt.toString)

        stdoutShouldHoldNoLine(Then, result, "- pushes")
        And(s"the human-readable output in the file $testsTxt should hold the line - pushes")
        withClue(result.debugString) {
          os.read.lines(build.workspace / testsTxt).map(line => escapeSequence.replaceAllIn(line, "").trim) should contain("- pushes")
        }
      }
    }
  }
}
