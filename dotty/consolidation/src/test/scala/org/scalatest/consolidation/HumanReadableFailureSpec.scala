package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.DecodedThrowable
import org.scalatest.events.RunOutcome
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableFailureSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val checkedInfo: String = """InfoProvided(message: "checked")"""

  private def testEndedBy(failure: String, messages: String*): BuiltNode.Test =
    labelledTestNode("have size 0", "- must have size 0", endedByFailure(failure).withMessages(messages.map(providedMessage)*))

  private def outputOfStackFlatSpecHolding(test: BuiltNode.Test): ColourMarkedOutput =
    outputOfRunHolding(suiteNode("StackFlatSpec")(scopeNode("A Stack")(test)))

  private def eventLogOfTestEndingThenAbortedBy(ending: String, aborted: String): String =
    completedRunOf(eventLogOfSuite("ParAbortSuite", """test "a", label "- a"""", """test "a": TestStarting""", ending, aborted))

  private def setupFailsSpecAbortedBy(aborted: String)(children: BuiltNode*): BuiltNode.Suite =
    suiteNode("SetupFailsSpec", endedByFailure(aborted))(children*)

  private def silentSpecWhoseFirstTestEndedAs(first: BuiltExecution): BuiltNode.Suite =
    suiteNode("SilentSpec")(
      testNode("first", first),
      testNode("second", BuiltExecution.succeeded.withMessages(providedMessage("""InfoProvided(message: "still checked")""")))
    )

  private val laterSpec: BuiltNode.Suite =
    suiteNode("LaterSpec")(testNode("later", BuiltExecution.succeeded.withMessages(providedMessage("""InfoProvided(message: "still checked")"""))))

  private def withThrowableAsItsOwnCause(execution: BuiltExecution): BuiltExecution =
    execution.copy(ending = execution.ending.map {
      case failed: FailureEnding.TestFailed =>
        failed.copy(throwable = failed.throwable.map { throwable =>
          lazy val itsOwnCause: DecodedThrowable = LinkedThrowables.relinked(throwable, Some(itsOwnCause))
          itsOwnCause
        })
      case other => other
    })

  Feature("A failure's or cancel's lines sit under its test's line") {

    Scenario("Each frame line sits under its throwable's first line, and a `Cause:` line where that first line sits") {
      Given("an event log of a test that fails with a throwable and a cause, each with a frame")
      val test = testEndedBy(
        """TestFailed(throwable: java.lang.IllegalStateException "not empty" frames ["samples.StackFlatSpec.check(StackFlatSpec.scala:9)"] caused by java.io.IOException "closed" frames ["samples.Stack.size(Stack.scala:3)"])"""
      )

      When("the library consolidates it")
      val output = outputOfStackFlatSpecHolding(test)

      Then("the throwable's first line and its `Cause:` line sit under the test's line, each with its frames under it")
      output should showLines(
        """- must have size 0 *** FAILED ***
          |  java.lang.IllegalStateException: not empty
          |    at samples.StackFlatSpec.check(StackFlatSpec.scala:9)
          |    ...
          |  Cause: java.io.IOException: closed
          |    at samples.Stack.size(Stack.scala:3)
          |    ...""".stripExpectedMargin
      )
    }

    Scenario("Each line of a throwable's multi-line message sits where its first line does, even one that starts like a frame line") {
      Given("an event log of a test that fails with a throwable whose message's second line starts with `at `")
      val test = testEndedBy(
        """TestFailed(throwable: java.lang.RuntimeException "database unreachable\nat host db-1" frames ["samples.StackFlatSpec.check(StackFlatSpec.scala:9)"])"""
      )

      When("the library consolidates it")
      val output = outputOfStackFlatSpecHolding(test)

      Then("the message's second line sits under the test's line with the throwable's first line, and the frame lines under both")
      output should showLines(
        """- must have size 0 *** FAILED ***
          |  java.lang.RuntimeException: database unreachable
          |  at host db-1
          |    at samples.StackFlatSpec.check(StackFlatSpec.scala:9)
          |    ...""".stripExpectedMargin
      )
    }

    Scenario("A cancel whose throwable is a `StackDepth` shows its message with the failed code's file and line, and no throwable line") {
      Given("an event log of a test cancelled with a `TestCanceledException`")
      val test = testEndedBy("""TestCanceled(throwable: org.scalatest.exceptions.TestCanceledException "no stack" at StackFlatSpec.scala:7)""", checkedInfo)

      When("the library consolidates it")
      val output = outputOfStackFlatSpecHolding(test)

      Then("the message and the failed code's file and line sit under the test's line, in yellow, before its messages")
      output should showLines(
        """- must have size 0 !!! CANCELED !!!
          |  no stack (StackFlatSpec.scala:7)
          |  [info] checked""".stripExpectedMargin
      )
      output.unindentedTreeLines should contain("{yellow}no stack (StackFlatSpec.scala:7){reset}")
    }

    Scenario("A failure whose message differs from its `StackDepth` throwable's shows its own message with the failed code's file and line") {
      Given("an event log of a test that fails with a message of its own and a `TestFailedException` with another")
      val test = testEndedBy(
        """TestFailed(message: "Expected an empty stack, but it held 1 item", throwable: org.scalatest.exceptions.TestFailedException "1 did not equal 0" at StackFlatSpec.scala:9)"""
      )

      When("the library consolidates it")
      val output = outputOfStackFlatSpecHolding(test)

      Then("the failure's own message and the failed code's file and line sit under the test's line, and the throwable's message shows nowhere")
      output should showLines(
        """- must have size 0 *** FAILED ***
          |  Expected an empty stack, but it held 1 item (StackFlatSpec.scala:9)""".stripExpectedMargin
      )
      output.plainTree should not include "1 did not equal 0"
    }

    Scenario("A failure whose message differs from that of a throwable that is not a `StackDepth` shows the throwable's first line") {
      Given("an event log of a test that fails with a message of its own and an `IllegalStateException` with another")
      val test = testEndedBy(
        """TestFailed(message: "Expected an empty stack", throwable: java.lang.IllegalStateException "not empty" frames ["samples.StackFlatSpec.check(StackFlatSpec.scala:9)"])"""
      )

      When("the library consolidates it")
      val output = outputOfStackFlatSpecHolding(test)

      Then("the throwable's first line and frames sit under the test's line, and the failure's own message shows nowhere")
      output should showLines(
        """- must have size 0 *** FAILED ***
          |  java.lang.IllegalStateException: not empty
          |    at samples.StackFlatSpec.check(StackFlatSpec.scala:9)
          |    ...""".stripExpectedMargin
      )
      output.plainTree should not include "Expected an empty stack"
    }

    Scenario("A failure's analysis follows its message, after an `Analysis:` line") {
      Given("an event log of a test that fails with a `TestFailedException` and an analysis")
      val test = testEndedBy(
        """TestFailed(throwable: org.scalatest.exceptions.TestFailedException "Stack(1) did not equal Stack(0)" at StackFlatSpec.scala:9, analysis: ["Stack(size: 1 -> 0)"])""",
        checkedInfo
      )

      When("the library consolidates it")
      val output = outputOfStackFlatSpecHolding(test)

      Then("the message, `Analysis:` and the analysis sit under the test's line, before its messages")
      output should showLines(
        """- must have size 0 *** FAILED ***
          |  Stack(1) did not equal Stack(0) (StackFlatSpec.scala:9)
          |  Analysis:
          |  Stack(size: 1 -> 0)
          |  [info] checked""".stripExpectedMargin
      )
    }

    Scenario("A test aborted by its DistributedTestRunnerSuite shows its abort line, then the throwable's lines under it") {
      Given("an event log of a test that holds only the SuiteAborted of the DistributedTestRunnerSuite running it")
      val abortedTest = endedByFailure(
        """SuiteAborted(message: "Exception encountered when invoking run on a nested suite - no fixture", throwable: java.lang.RuntimeException "no fixture")"""
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suiteNode("ParAbortSuite")(testNode("a", abortedTest)))

      Then("the test's abort line sits under the suite's name line, with the throwable's lines under it, in red")
      output should showLines(
        """ParAbortSuite:
          |  - a *** ABORTED ***
          |    java.lang.RuntimeException: no fixture
          |      ...""".stripExpectedMargin
      )
      output.unindentedTreeLines should contain allOf ("{red}- a *** ABORTED ***{reset}", "{red}java.lang.RuntimeException: no fixture{reset}", "{red}...{reset}")
    }

    Scenario("A test that succeeded, then was aborted by its DistributedTestRunnerSuite, shows its abort line in place of its success") {
      Given("an event log of a test that succeeds, then holds the SuiteAborted of the DistributedTestRunnerSuite running it")
      val eventLog = eventLogOfTestEndingThenAbortedBy(
        """test "a": TestSucceeded""",
        """test "a": SuiteAborted(message: "no teardown", throwable: java.lang.RuntimeException "no teardown")"""
      )

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the test's abort line, with the throwable's lines under it, replaces its success line")
      output should showLines(
        """- a *** ABORTED ***
          |  java.lang.RuntimeException: no teardown
          |    ...""".stripExpectedMargin
      )
      output.plainTreeLines.map(_.trim) should not contain "- a"
    }

    Scenario("A test that failed, then was aborted by its DistributedTestRunnerSuite, shows its abort line in place of its failure") {
      Given("an event log of a test that fails, then holds the SuiteAborted of the DistributedTestRunnerSuite running it")
      val eventLog = eventLogOfTestEndingThenAbortedBy(
        """test "a": TestFailed(message: "2 did not equal 3")""",
        """test "a": SuiteAborted(message: "no teardown", throwable: java.lang.RuntimeException "no teardown")"""
      )

      When("the library consolidates it")
      val output = outputAssembledFrom(eventLog)

      Then("the test's abort line, with the throwable's lines under it, replaces its failure lines")
      output should showLines(
        """- a *** ABORTED ***
          |  java.lang.RuntimeException: no teardown
          |    ...""".stripExpectedMargin
      )
      output.plainTree should (not include "- a *** FAILED ***" and not include "2 did not equal 3")
    }
  }

  Feature("A suite's abort sits under its name line") {

    Scenario("A suite aborted with a throwable shows its abort line, then the throwable's lines under it") {
      Given("an event log of a suite that aborts with a `RuntimeException` before its first test")
      val suite = setupFailsSpecAbortedBy("""SuiteAborted(throwable: java.lang.RuntimeException "database unreachable")""")(
        labelledTestNode("read", "- should read", BuiltExecution.notRun)
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the abort line and the throwable's lines sit under the suite's name line, in red, then the count of what did not run")
      output should showLines(
        """SetupFailsSpec:
          |  samples.SetupFailsSpec *** ABORTED ***
          |    java.lang.RuntimeException: database unreachable
          |      ...""".stripExpectedMargin
      )
      output.plainSubtreeAt("SetupFailsSpec:").linesIterator.toVector.last should (startWith("  (") and endWith(" not run)"))
      output.unindentedTreeLines should contain allOf (
        "{red}samples.SetupFailsSpec *** ABORTED ***{reset}",
        "{red}java.lang.RuntimeException: database unreachable{reset}",
        "{red}...{reset}"
      )
    }

    Scenario("A suite aborted with a `StackDepth` throwable shows its message with the failed code's file and line") {
      Given("an event log of a suite that aborts with a message and a `TestFailedException`")
      val suite = setupFailsSpecAbortedBy(
        """SuiteAborted(message: "Exception encountered when invoking run on a nested suite - database unreachable", throwable: org.scalatest.exceptions.TestFailedException "database unreachable" at SetupFailsSpec.scala:5)"""
      )()

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the message and the failed code's file and line sit under the abort line, with no throwable line")
      output.plainSubtreeAt("samples.SetupFailsSpec *** ABORTED ***") shouldBe
        """samples.SetupFailsSpec *** ABORTED ***
          |  Exception encountered when invoking run on a nested suite - database unreachable (SetupFailsSpec.scala:5)""".stripExpectedMargin
    }

    Scenario("A suite aborted with a message that differs from that of a throwable that is not a `StackDepth` shows the throwable's lines") {
      Given("an event log of a suite that aborts with a message of its own and a `RuntimeException` with another")
      val suite = setupFailsSpecAbortedBy(
        """SuiteAborted(message: "Exception encountered when attempting to run a suite with class name: samples.SetupFailsSpec", throwable: java.lang.RuntimeException "database unreachable")"""
      )()

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the abort line and the throwable's lines sit under the suite's name line, and the abort's own message shows nowhere")
      output should showLines(
        """SetupFailsSpec:
          |  samples.SetupFailsSpec *** ABORTED ***
          |    java.lang.RuntimeException: database unreachable
          |      ...""".stripExpectedMargin
      )
      output.plainTree should not include "Exception encountered when attempting to run a suite"
    }

    Scenario("A suite that aborted after some of its children ran shows its abort line after them") {
      Given("an event log of a suite that aborts after its first test, before its nested suite starts")
      val suite = suiteNode("PartlyRunSpec", abortedByRuntimeException("database unreachable"))(
        testNode("ran", BuiltExecution.succeeded),
        suiteNode("InnerSpec", BuiltExecution.notRun)(testNode("inner", BuiltExecution.notRun))
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(suite)

      Then("the nested suite shows `*** NOT RUN ***` under its name line, and the outer suite's abort follows its children")
      output should showLines(
        """PartlyRunSpec:
          |  - ran
          |  InnerSpec:
          |    samples.InnerSpec *** NOT RUN ***
          |  samples.PartlyRunSpec *** ABORTED ***""".stripExpectedMargin
      )
    }
  }

  Feature("An event with an empty message and a throwable with no message") {

    Scenario("A failed test shows its throwable's class and frames, and every other test's output still shows") {
      Given("an event log of a test that fails with an empty message and a throwable with no message, then a test that succeeds")
      val first = endedByFailure("""TestFailed(message: "", throwable: java.lang.IllegalStateException frames ["samples.SilentSpec.check(SilentSpec.scala:9)"])""")

      When("the library consolidates it")
      val output = outputOfRunHolding(silentSpecWhoseFirstTestEndedAs(first))

      Then("the failure shows the throwable's class and frames, and the second test and its message follow")
      output should showLines(
        """- first *** FAILED ***
          |  java.lang.IllegalStateException:
          |    at samples.SilentSpec.check(SilentSpec.scala:9)
          |    ...
          |- second
          |  [info] still checked""".stripExpectedMargin
      )
    }

    Scenario("A failure with an empty message and a message-less `StackDepth` throwable shows the failing code's file and line") {
      Given("an event log of a test that fails with an empty message and a `TestFailedException` with no message, then a test that succeeds")
      val first = endedByFailure("""TestFailed(message: "", throwable: org.scalatest.exceptions.TestFailedException null at SilentSpec.scala:9)""")

      When("the library consolidates it")
      val output = outputOfRunHolding(silentSpecWhoseFirstTestEndedAs(first))

      Then("the failure shows the failed code's file and line after an empty message, with no throwable line, and the second test follows")
      output.plainSubtreeAt("- first *** FAILED ***") shouldBe
        """- first *** FAILED ***
          |   (SilentSpec.scala:9)""".stripExpectedMargin
      output should showLines(
        """- first *** FAILED ***
          |- second""".stripExpectedMargin
      )
    }

    Scenario("A failed test whose throwable is its own cause shows the throwable once") {
      Given("an event log of a test that fails with an empty message and a throwable with no message that is its own cause")
      val first = withThrowableAsItsOwnCause(
        endedByFailure("""TestFailed(message: "", throwable: java.lang.IllegalStateException frames ["samples.SilentSpec.check(SilentSpec.scala:9)"])""")
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(silentSpecWhoseFirstTestEndedAs(first))

      Then("the failure shows the throwable's class and frames once, with no `Cause:` line, and the second test follows")
      output.plainSubtreeAt("- first *** FAILED ***") shouldBe
        """- first *** FAILED ***
          |  java.lang.IllegalStateException:
          |    at samples.SilentSpec.check(SilentSpec.scala:9)
          |    ...""".stripExpectedMargin
      output should showLines(
        """- first *** FAILED ***
          |- second""".stripExpectedMargin
      )
    }

    Scenario("A canceled test shows its throwable's class and frames, and every other test's output still shows") {
      Given("an event log of a test canceled with an empty message and a throwable with no message, then a test that succeeds")
      val first = endedByFailure("""TestCanceled(message: "", throwable: java.lang.IllegalStateException frames ["samples.SilentSpec.check(SilentSpec.scala:9)"])""")

      When("the library consolidates it")
      val output = outputOfRunHolding(silentSpecWhoseFirstTestEndedAs(first))

      Then("the cancel shows the throwable's class and frames, and the second test and its message follow")
      output should showLines(
        """- first !!! CANCELED !!!
          |  java.lang.IllegalStateException:
          |    at samples.SilentSpec.check(SilentSpec.scala:9)
          |    ...
          |- second
          |  [info] still checked""".stripExpectedMargin
      )
    }

    Scenario("An aborted suite shows its throwable's class, and every other suite's output still shows") {
      Given("an event log of a suite that aborts with an empty message and a throwable with no message, then a suite whose test succeeds")
      val silentSpec = suiteNode("SilentSpec", endedByFailure("""SuiteAborted(message: "", throwable: java.lang.IllegalStateException)"""))(
        testNode("first", BuiltExecution.notRun)
      )

      When("the library consolidates it")
      val output = outputOfRunHolding(laterSpec, silentSpec)

      Then("the abort shows the throwable's class, and the other suite, its test and its message show too")
      output should showLines(
        """SilentSpec:
          |  samples.SilentSpec *** ABORTED ***
          |    java.lang.IllegalStateException:""".stripExpectedMargin
      )
      output should showLines(
        """LaterSpec:
          |  - later
          |    [info] still checked""".stripExpectedMargin
      )
    }

    Scenario("An aborted run shows its throwable's class, and every other run's output still shows") {
      Given("an event log of a run that aborts with an empty message and a throwable with no message, and another run whose test succeeds")
      val abortedRun = assembledRun(
        assembledEventStream(
          outcome = Some(RunOutcome.Aborted),
          abort = Some(runAbortedBy("""RunAborted(message: "", throwable: java.lang.OutOfMemoryError)"""))
        )
      )
      val laterRun = assembledRun(assembledEventStream(Vector(laterSpec)))

      When("the library consolidates both runs")
      val output = outputOfRuns(abortedRun, laterRun)

      Then("the later run's suite, test and message come first, then the aborted run's line with the throwable's class")
      output should showLines(
        """LaterSpec:
          |  - later
          |    [info] still checked
          |Run 1:
          |  *** RUN ABORTED ***
          |    java.lang.OutOfMemoryError:""".stripExpectedMargin
      )
    }
  }
}
