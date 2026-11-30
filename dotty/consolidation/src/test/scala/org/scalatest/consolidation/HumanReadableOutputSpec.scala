package org.scalatest.consolidation

import org.scalatest.events.RunOutcome
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HumanReadableOutputSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val succeeded: BuiltExecution = BuiltExecution.endedAs(NodeOutcome.Succeeded)

  private def moduleFailureLinesOf(failure: String): Vector[String] = {
    val module = consolidatedModule(runs = Vector.empty, attachments = Attachments(Vector(failure), Vector.empty))
    humanReadableOutputOf(consolidatedRoot(Vector(module))).plainTreeLines.drop(2)
  }

  private def colouredLinesOf(root: ConsolidatedRoot): Vector[String] = humanReadableOutputOf(root).unindentedTreeLines

  private def colouredLinesOfRun(run: AssembledRun): Vector[String] = colouredLinesOf(consolidatedRoot(Vector(consolidatedModule(Vector(run)))))

  private def colouredLinesOfTestWithMessage(message: String): Vector[String] =
    outputOfRunHolding(suiteNode("CalculatorSuite")(testNode("adds", succeeded.withMessages(providedMessage(message))))).unindentedTreeLines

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

  "The line of" when {

    "a module" should {
      "be cyan" in {
        colouredLinesOf(consolidatedRoot()) should contain("{cyan}[core.test]{reset}")
      }
    }

    "a run" should {
      "be cyan" in {
        colouredLinesOfRun(assembledRun(output = Vector(stdout("dividing now")))) should contain("{cyan}Run 1:{reset}")
      }
    }

    "the root" should {
      "be cyan" in {
        colouredLinesOf(consolidatedRoot(attachments = Attachments(Vector.empty, Vector(CapturedLine.Stdout("discovering tests"))))) should
          contain("{cyan}Consolidated tests:{reset}")
      }
    }

    "a suite's name" should {
      "be green" in {
        outputOfRunHolding(suiteNode("CalculatorSuite")()).unindentedTreeLines should contain("{green}CalculatorSuite:{reset}")
      }
    }

    "a suite that did not run" should {
      "show its not-run line in red" in {
        outputOfRunHolding(suiteNode("CalculatorSuite", BuiltExecution.notRun)()).unindentedTreeLines should
          contain("{red}samples.CalculatorSuite *** NOT RUN ***{reset}")
      }
    }

    "a captured stdout line" should {
      "carry no colour" in {
        colouredLinesOfRun(assembledRun(output = Vector(stdout("dividing now")))) should contain("[stdout] dividing now")
      }
    }

    "a run that stopped" should {
      "end with the run's stop line, in red" in {
        colouredLinesOfRun(assembledRun(assembledEventStream(outcome = Some(RunOutcome.Stopped)))).lastOption shouldBe
          Some("{red}*** RUN STOPPED ***{reset}")
      }
    }

    "a run that aborted" should {
      "show the run's abort and the lines under it in red" in {
        val abort = runAbortedBy("""RunAborted(message: "out of memory", throwable: java.lang.OutOfMemoryError "Java heap space")""")
        colouredLinesOfRun(assembledRun(assembledEventStream(outcome = Some(RunOutcome.Aborted), abort = Some(abort)))).drop(2) shouldBe Vector(
          "{red}*** RUN ABORTED ***{reset}",
          "{red}out of memory{reset}",
          "{red}java.lang.OutOfMemoryError: Java heap space{reset}",
          "{red}...{reset}"
        )
      }
    }

    "the root's failures" should {
      "show the root's abort and each failure in red" in {
        colouredLinesOf(consolidatedRoot(attachments = Attachments(Vector("discovery failed"), Vector.empty))).takeRight(2) shouldBe Vector(
          "{red}*** CONSOLIDATED TESTS ABORTED ***{reset}",
          "{red}discovery failed{reset}"
        )
      }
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
