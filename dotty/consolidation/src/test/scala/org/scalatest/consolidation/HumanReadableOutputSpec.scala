package org.scalatest.consolidation

import org.scalatest.events.RunOutcome
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HumanReadableOutputSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def moduleFailureLinesOf(failure: String): Vector[String] =
    outputOfModule(consolidatedModule(runs = Vector.empty, outcome = Some(NodeOutcome.Aborted), attachments = Attachments(Vector(failure), Vector.empty)))
      .plainTreeLines
      .drop(2)

  private def colouredLinesOfRootWith(attachments: Attachments): Vector[String] =
    outputOfModule(consolidatedModule(), rootAttachments = attachments).unindentedTreeLines

  private def colouredLinesOfRun(run: AssembledRun): Vector[String] = outputOfRuns(run).unindentedTreeLines

  private def colouredLinesOfTestWithMessage(message: String): Vector[String] =
    outputOfRunHolding(suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.succeeded.withMessages(providedMessage(message))))).unindentedTreeLines

  "A scope's label that holds two lines" when {
    val lines = outputOfRunHolding(abortedSpecWithTwoLineScopeOpen).plainTreeLines

    "its scope has an outcome" should {
      "carry the outcome's suffix on its last line" in {
        lines.map(_.trim) should contain("in base 2 *** ABORTED ***")
      }
    }

    "shown" should {
      "put each of its lines at the scope's depth" in {
        lines.mkString("\n") should include("\n    A calculator\n    in base 2")
      }
    }
  }

  "A text of the output" when {

    "it is only line breaks" should {
      "show as one empty line" in {
        moduleFailureLinesOf("\n\n") shouldBe Vector("    ")
      }
    }

    "it holds an empty line between two others" should {
      "keep the empty line" in {
        moduleFailureLinesOf("first\n\nthird") shouldBe Vector("    first", "    ", "    third")
      }
    }

    "it ends with several line breaks" should {
      "drop every empty line after its last text" in {
        moduleFailureLinesOf("first\n\n\n") shouldBe Vector("    first")
      }
    }
  }

  "A test with no outcome" should {
    "show its label alone, in green" in {
      outputOfRunHolding(suiteNode("CalculatorSuite")(testNode("adds"))).unindentedTreeLines should contain("{green}- adds{reset}")
    }
  }

  "A test failed with an empty message and a property check failure with no message" should {
    "show no file and line" in {
      val failed = endedByFailure(
        """TestFailed(message: "", throwable: org.scalatest.exceptions.GeneratorDrivenPropertyCheckFailedException null at SilentSpec.scala:9 property check)"""
      )
      outputOfRunHolding(suiteNode("SilentSpec")(testNode("first", failed))).plainTree should not include "SilentSpec.scala:9"
    }
  }

  "The line of a module" should {
    "be cyan" in {
      outputOfModule(consolidatedModule()).unindentedTreeLines should contain("{cyan}[core.test]{reset}")
    }
  }

  "The line of a run" should {
    "be cyan" in {
      colouredLinesOfRun(assembledRun(output = Vector(stdout("dividing now")))) should contain("{cyan}Run 1:{reset}")
    }
  }

  "The line of the root" should {
    "be cyan" in {
      colouredLinesOfRootWith(Attachments(Vector.empty, Vector(CapturedLine.Stdout("discovering tests")))) should contain("{cyan}Consolidated tests:{reset}")
    }
  }

  "The line of a suite's name" should {
    "be green" in {
      outputOfRunHolding(suiteNode("CalculatorSuite")()).unindentedTreeLines should contain("{green}CalculatorSuite:{reset}")
    }
  }

  "A suite that did not run" should {
    "show its not-run line in red" in {
      outputOfRunHolding(suiteNode("CalculatorSuite", BuiltExecution.notRun)()).unindentedTreeLines should
        contain("{red}samples.CalculatorSuite *** NOT RUN ***{reset}")
    }
  }

  "A captured stdout line" should {
    "carry no colour" in {
      colouredLinesOfRun(assembledRun(output = Vector(stdout("dividing now")))) should contain("[stdout] dividing now")
    }
  }

  "A run that has the outcome stopped" should {
    "end with the run's stop line, in red" in {
      colouredLinesOfRun(assembledRun(assembledEventStream(recordedOutcome = Some(RunOutcome.Stopped)))).lastOption shouldBe
        Some("{red}*** RUN STOPPED ***{reset}")
    }
  }

  "A run that has the outcome aborted" should {
    "show the run's abort and the lines under it in red" in {
      val abort = runAbortedBy("""RunAborted(message: "out of memory", throwable: java.lang.OutOfMemoryError "Java heap space")""")
      colouredLinesOfRun(assembledRun(assembledEventStream(recordedOutcome = Some(RunOutcome.Aborted), abort = Some(abort)))).drop(2) shouldBe Vector(
        "{red}*** RUN ABORTED ***{reset}",
        "{red}out of memory{reset}",
        "{red}java.lang.OutOfMemoryError: Java heap space{reset}",
        "{red}...{reset}"
      )
    }
  }

  "A failure attached to the root" should {
    "be red" in {
      colouredLinesOfRootWith(Attachments(Vector("discovery failed"), Vector.empty)) should contain("{red}discovery failed{reset}")
    }
  }

  "A message" when {

    "it is an info, a note or markup" should {
      "be green" in {
        val messages = Vector("""InfoProvided(message: "checked")""", """NoteProvided(message: "a note")""", """MarkupProvided(text: "*markup*")""")
        messages.flatMap(colouredLinesOfTestWithMessage) should contain allOf ("{green}[info] checked{reset}", "{green}[note] a note{reset}", "{green}[markup] *markup*{reset}")
      }
    }

    "it is an alert" should {
      "be yellow" in {
        colouredLinesOfTestWithMessage("""AlertProvided(message: "an alert")""") should contain("{yellow}[alert] an alert{reset}")
      }
    }

    "a suite sent it after its first test, which a filtering character omits" should {
      "sit before the suite's second test" in {
        val emptiedAfterPushes = BuiltExecution(messages = Vector(PlacedMessage(providedInfo("emptied"), childrenBefore = 1)))
        val stackSpec = suiteNode("StackSpec", emptiedAfterPushes)(testNode("pushes", BuiltExecution.succeeded), testNode("pops", endedByFailure("""TestFailed(message: "the stack is empty")""")))
        val lines = plainLinesUnder(FilteringCharacter.SucceededTests)(rootOfRunHolding(stackSpec))
        lines.dropWhile(_ != "[info] emptied").take(2) shouldBe Vector("[info] emptied", "- pops *** FAILED ***")
      }
    }

    "it carries a throwable" should {
      "show the throwable's lines in the message's colour" in {
        colouredLinesOfTestWithMessage("""AlertProvided(message: "slow", throwable: java.lang.IllegalStateException "late")""").takeRight(2) shouldBe Vector(
          "{yellow}java.lang.IllegalStateException: late{reset}",
          "{yellow}...{reset}"
        )
      }
    }
  }
}
