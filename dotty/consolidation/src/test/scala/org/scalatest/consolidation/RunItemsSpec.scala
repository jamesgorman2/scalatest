package org.scalatest.consolidation

import org.scalatest.events.BuiltRunItem
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class RunItemsSpec extends AnyWordSpec with Matchers {

  private def notationsOf(eventLog: String): Vector[String] =
    RunItems.builtFrom(TestRunPart.Events(eventLog.stripMargin)).collect { case BuiltRunItem.Event(built) => built.notation }

  private val stackStructure = "structure\n  suite \"StackSuite\", class \"samples.StackSuite\""

  "The items of a run built from notation" should {

    "have the report of a test class before the first structure of its suite, and not before a further one" in {
      notationsOf(
        """run started
          |structure
          |  suite "StackSuite", class "samples.StackSuite"
          |structure
          |  suite "StackSuite", class "samples.StackSuite""""
      ) shouldBe Vector("run started", """test class "samples.StackSuite" starting""", stackStructure, stackStructure)
    }

    "report a wrapper suite's test class by the class's own name" in {
      notationsOf(
        """structure
          |  suite "RetryingSuite", class "samples.RetryingSuite", test class "samples.StackSuite""""
      ).head shouldBe """test class "samples.StackSuite" starting"""
    }

    "have no report of a nested suite's class" in {
      notationsOf(
        """structure
          |  suite "StackSuite", class "samples.StackSuite"
          |structure under suite "StackSuite"
          |  suite "HelperSuite", class "samples.HelperSuite""""
      ).filter(_.startsWith("test class ")) shouldBe Vector("""test class "samples.StackSuite" starting""")
    }

    "have only the report that the notation has" in {
      notationsOf(
        """test class "samples.StackSuite" starting
          |run started
          |structure
          |  suite "StackSuite", class "samples.StackSuite""""
      ) shouldBe Vector("""test class "samples.StackSuite" starting""", "run started", stackStructure)
    }
  }
}
