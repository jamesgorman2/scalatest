package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.HumanReadable

@HumanReadable
final class TestCommandFilteringCharactersSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with SharedFixtureBuilds
    with FixtureBuildSteps
    with CoreTestCommandStep {

  private val testsTxt: os.SubPath = os.sub / "tests.txt"

  private val sharedStackSpecBuild: SharedFixtureBuild =
    sharedFixtureBuild(
      FixtureName.filtering,
      WorkspaceReset.noModuleFolders
        .and(WorkspaceReset.fixtureFiles(os.sub / "core", os.sub / "queue"))
        .and(WorkspaceReset.nothingAt(testsTxt))
    )(_ => ())

  private final case class DataTable(header: Seq[String], rows: Seq[Seq[String]]) {

    private val headerAndRows: Seq[Seq[String]] = header +: rows

    private val columnWidths: Seq[Int] = header.indices.map(column => headerAndRows.map(_(column).length).max)

    def text: String = headerAndRows.map(row).mkString("\n")

    private def row(cells: Seq[String]): String = cells.zip(columnWidths).map(padded).mkString("    | ", " | ", " |")

    private def padded(cell: String, width: Int): String = cell.padTo(width, ' ')
  }

  private val stackSpecsScopesAndTests: DataTable =
    DataTable(
      Seq("scope", "test", "what the test does"),
      Seq(
        Seq("A stack", "pushes", "sends the note pushed, then succeeds"),
        Seq("A stack", "pops", "sends the info checked, the markup popped and the note noted, then fails"),
        Seq("A stack", "peeks", "is ignored"),
        Seq("A stack", "clears", "is pending"),
        Seq("when empty in A set", "has size 0", "succeeds")
      )
    )

  private sealed trait StackSpecScope {

    def name: String

    protected def depth: Int

    def line: String = indented(depth)(s"""describe("$name") {""")

    def closingLine: String = indented(depth)("}")

    def indentedInside(code: String): String = indented(depth + 1)(code)
  }

  private enum ExistingScope(val name: String, protected val depth: Int) extends StackSpecScope {
    case ASet extends ExistingScope("A set", 1)
    case WhenEmpty extends ExistingScope("when empty", 2)
  }

  private enum PendingScopeToAdd(val name: String) extends StackSpecScope {
    case AQueue extends PendingScopeToAdd("A queue")
    case AHeap extends PendingScopeToAdd("A heap")

    protected def depth: Int = 1
  }

  private enum TestOfAPendingScope(val description: String, val source: String) {
    case Shrinks extends TestOfAPendingScope("shrinks, which fails", """it("shrinks") { fail("the heap is empty") }""")
    case Skips extends TestOfAPendingScope("skips, which is ignored", """ignore("skips") {}""")
    case Grows extends TestOfAPendingScope("grows, which succeeds", """it("grows") {}""")
  }

  private final class StackSpecSample(build: FixtureBuild) {

    private val fileName: String = "StackSpec.scala"

    def addPendingScope(scope: PendingScopeToAdd, test: Option[TestOfAPendingScope]): Unit = {
      val testLines = test.toSeq.map(added => scope.indentedInside(added.source))
      val scopeLines = Seq(scope.line) ++ testLines ++ Seq(scope.indentedInside("pending"), scope.closingLine)
      val aSetLine = ExistingScope.ASet.line
      build.replaceInSample(fileName, aSetLine, (scopeLines ++ Seq("", aSetLine)).mkString("\n"))
    }

    def sendInfoOutsideTheTests(scope: StackSpecScope, info: String): Unit =
      build.replaceInSample(fileName, scope.line, Seq(scope.line, scope.indentedInside(s"""info("$info")""")).mkString("\n"))
  }

  extension (build: FixtureBuild) {

    private def stackSpec: StackSpecSample = new StackSpecSample(build)
  }

  private def givenTheBackground(): Unit = {
    givenABuildThatAddsTheMillPlugin()
    And(
      "the build's JVM test module core.test tests with com.edc::scalatest at that release and holds the suite StackSpec, an AnyFunSpec with these scopes and tests:\n" +
        stackSpecsScopesAndTests.text
    )
    andEachArgumentReachesMillAsWritten()
  }

  private def andStackSpecAlsoHoldsThePendingScope(build: FixtureBuild, scope: PendingScopeToAdd, test: Option[TestOfAPendingScope]): Unit = {
    val testsOfTheScope =
      test match {
        case Some(only) => s"holds only the test ${only.description}"
        case None       => "holds no test"
      }
    And(s"StackSpec also holds the scope ${scope.name}, which is pending and $testsOfTheScope")
    build.stackSpec.addPendingScope(scope, test)
  }

  private def andTheScopeSendsTheInfoOutsideItsTest(build: FixtureBuild, scope: StackSpecScope, info: String): Unit = {
    And(s"StackSpec's scope ${scope.name} sends the info $info outside its test")
    build.stackSpec.sendInfoOutsideTheTests(scope, info)
  }

  private def stdoutShouldHoldTheLine(keyword: String => Unit, result: TestCommandResult, line: String): Unit =
    outputShouldHoldTheLine(keyword, "on stdout", result.trimmedHumanReadableLines, result, line)

  private def theFileShouldHoldTheLine(keyword: String => Unit, build: FixtureBuild, file: os.SubPath, result: TestCommandResult, line: String): Unit =
    outputShouldHoldTheLine(keyword, s"in the file $file", build.humanReadableOutputFile(file).trimmedUncolouredLines, result, line)

  private def outputShouldHoldTheLine(keyword: String => Unit, place: String, trimmedLines: Seq[String], result: TestCommandResult, line: String): Unit = {
    keyword(s"the human-readable output $place should hold the line $line")
    withClue(result.debugString) {
      trimmedLines should contain(line)
    }
  }

  private def stdoutShouldHoldNoLine(keyword: String => Unit, result: TestCommandResult, line: String): Unit = {
    keyword(s"the human-readable output on stdout should hold no line $line")
    withClue(result.debugString) {
      // Stdout holding no human-readable output would hold no line trivially.
      result.humanReadableLines should not be empty
      result.trimmedHumanReadableLines should not contain line
    }
  }

  private def andTheLineShouldAppearOneLevelUnder(result: TestCommandResult, line: String, headerLine: String): Unit = {
    And(s"the line $line should appear under the line $headerLine, indented one level deeper")
    withClue(result.debugString) {
      result.subtreeOf(headerLine).drop(1) should contain(indented(1)(line))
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
      Scenario(s"The filtering character $character omits $line") {
        sharedStackSpecBuild.use { build =>
          givenTheBackground()
          val result = whenInvokedWith(s"-oH$character")(build.runTestCommand)

          stdoutShouldHoldNoLine(Then, result, line)
          stdoutShouldHoldTheLine(And, result, "- pops *** FAILED ***")
        }
      }
    }

    Scenario("The filtering character r omits a pending scope") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andStackSpecAlsoHoldsThePendingScope(build, PendingScopeToAdd.AQueue, None)
        val result = whenInvokedWith("-oHr")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "A queue (pending)")
        stdoutShouldHoldTheLine(And, result, "- pops *** FAILED ***")
      }
    }

    Scenario("Without a filtering character, every line is shown") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andStackSpecAlsoHoldsThePendingScope(build, PendingScopeToAdd.AQueue, None)
        val result = whenInvokedWith("-oH")(build.runTestCommand)

        val everyLine = Seq("- pushes", "- peeks !!! IGNORED !!!", "- clears (pending)", "[info] checked", "[markup] popped", "A queue (pending)")
        Then(s"the human-readable output on stdout should hold each of these lines:\n${DataTable(Seq("line"), everyLine.map(Seq(_))).text}")
        withClue(result.debugString) {
          result.trimmedHumanReadableLines should contain allElementsOf everyLine
        }
      }
    }

    Scenario("The filtering character o keeps a note") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHo")(build.runTestCommand)

        stdoutShouldHoldTheLine(Then, result, "[note] noted")
      }
    }

    Scenario("Two filtering characters on one argument each omit their lines") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHcx")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "- pushes")
        stdoutShouldHoldNoLine(And, result, "- peeks !!! IGNORED !!!")
      }
    }

    Scenario("Under c, each succeeded execution of a test is omitted") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        And("core.test also holds the suite RetrySpec, an AnyFunSpec whose test retries is executed twice in one execution of the suite, failing first and succeeding second")
        build.addSuites("RetrySpec")
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldTheLine(Then, result, "- retries *** FAILED ***")
        stdoutShouldHoldNoLine(And, result, "- retries")
      }
    }

    Scenario("Under c, the note pushed attached to the omitted test pushes is omitted") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "[note] pushed")
      }
    }

    Scenario("Under c, the info built attached to the omitted scope when empty is omitted") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andTheScopeSendsTheInfoOutsideItsTest(build, ExistingScope.WhenEmpty, "built")
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "[info] built")
      }
    }

    Scenario("Under c, the info checked attached to the kept test pops is kept") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldTheLine(Then, result, "[info] checked")
      }
    }

    Scenario("Under r, the info attached to a pending scope kept as a header is omitted") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andStackSpecAlsoHoldsThePendingScope(build, PendingScopeToAdd.AHeap, Some(TestOfAPendingScope.Shrinks))
        andTheScopeSendsTheInfoOutsideItsTest(build, PendingScopeToAdd.AHeap, "heaped")
        val result = whenInvokedWith("-oHr")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "[info] heaped")
      }
    }

    Scenario("Under r, a pending scope holding a failed test keeps its line above that test") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andStackSpecAlsoHoldsThePendingScope(build, PendingScopeToAdd.AHeap, Some(TestOfAPendingScope.Shrinks))
        val result = whenInvokedWith("-oHr")(build.runTestCommand)

        stdoutShouldHoldTheLine(Then, result, "A heap (pending)")
        andTheLineShouldAppearOneLevelUnder(result, "- shrinks *** FAILED ***", "A heap (pending)")
      }
    }

    Scenario("Under c, a succeeded test that runs a suite keeps its line above that suite") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        And("core.test also holds the suite OuterSpec, an AnyFunSpec whose test delegates runs the suite InnerSuite, then succeeds")
        build.addSuites("OuterSpec", "InnerSuite")
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldTheLine(Then, result, "- delegates")
        andTheLineShouldAppearOneLevelUnder(result, "InnerSuite:", "- delegates")
      }
    }

    Scenario("Under rx, a pending scope whose only test is ignored is omitted") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andStackSpecAlsoHoldsThePendingScope(build, PendingScopeToAdd.AHeap, Some(TestOfAPendingScope.Skips))
        val result = whenInvokedWith("-oHrx")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "A heap (pending)")
      }
    }

    Scenario("Nested scopes whose one test succeeded are omitted under c") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "A set")
        stdoutShouldHoldNoLine(And, result, "when empty")
      }
    }

    Scenario("A scope with a test left after c is kept") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldTheLine(Then, result, "A stack")
      }
    }

    Scenario("Under c, a scope whose only test succeeded is omitted though it holds a message") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andTheScopeSendsTheInfoOutsideItsTest(build, ExistingScope.WhenEmpty, "built")
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "when empty")
      }
    }

    Scenario("Under c, a pending scope whose one test succeeded is omitted") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andStackSpecAlsoHoldsThePendingScope(build, PendingScopeToAdd.AHeap, Some(TestOfAPendingScope.Grows))
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "A heap (pending)")
      }
    }

    Scenario("Under c, a scope with no children is kept") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        andStackSpecAlsoHoldsThePendingScope(build, PendingScopeToAdd.AQueue, None)
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        stdoutShouldHoldTheLine(Then, result, "A queue (pending)")
      }
    }

    val linesOfNodesFilteringNeverOmits = Seq("[queue.test]", "Run 1:", "QueueSpec:")

    for (line <- linesOfNodesFilteringNeverOmits) {
      Scenario(s"Under c, the line $line of a node holding only succeeded tests is kept") {
        sharedStackSpecBuild.use { build =>
          givenTheBackground()
          And(
            "the build also has the JVM test module queue.test, which tests with com.edc::scalatest at that release and holds only the suite QueueSpec, " +
              "an AnyFunSpec whose one test enqueues requests that the run stop, then succeeds"
          )
          addModuleWhoseTestModuleHolds(build, "queue", "QueueSpec")
          val result = whenInvokedWith("queue.test", "-oHc")(build.runTestCommand)

          stdoutShouldHoldTheLine(Then, result, line)
        }
      }
    }

    Scenario("The summary line under c still counts the succeeded tests") {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHc")(build.runTestCommand)

        Then("the summary line on stdout should count 2 succeeded tests")
        withClue(result.debugString) {
          result.summaryLine.map(_.contains("succeeded 2,")) shouldBe Some(true)
        }
      }
    }

    Scenario("c on -oH leaves the file's succeeded tests", AreaTag.Json) {
      sharedStackSpecBuild.use { build =>
        givenTheBackground()
        val result = whenInvokedWith("-oHc", "-fH", testsTxt.toString)(build.runTestCommand)

        stdoutShouldHoldNoLine(Then, result, "- pushes")
        theFileShouldHoldTheLine(And, build, testsTxt, result, "- pushes")
      }
    }
  }
}
