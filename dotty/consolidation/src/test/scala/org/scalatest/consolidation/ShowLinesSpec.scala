package org.scalatest.consolidation

import org.scalatest.exceptions.TestFailedException
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ShowLinesSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def outputOf(tree: String): ColourMarkedOutput = ColourMarkedOutput(tree.stripExpectedMargin.linesIterator.toVector :+ "summary line")

  private val stackAndQueue = outputOf(
    """[core.test]
      |  {green}StackSuite:{reset}
      |    {green}A Stack{reset}
      |      {green}- pushes{reset}
      |      {green}- pops{reset}
      |    {green}A Queue{reset}
      |      {green}- polls{reset}"""
  )

  "Showing an outline's lines" should {

    "match the plain lines the outline names, in its order and relative indentation, among lines it leaves out" in {
      stackAndQueue should showLines(
        """A Stack
          |  - pops
          |A Queue""".stripExpectedMargin
      )
    }

    "not match a line that sits under another parent than the line above it in the outline" in {
      stackAndQueue should not(
        showLines(
          """A Stack
            |  - polls""".stripExpectedMargin
        )
      )
    }

    "not match a line that sits under another parent than its sibling above it in the outline" in {
      stackAndQueue should not(
        showLines(
          """- pops
            |- polls""".stripExpectedMargin
        )
      )
    }

    "not match lines in another order than the outline's" in {
      stackAndQueue should not(
        showLines(
          """- pops
            |- pushes""".stripExpectedMargin
        )
      )
    }

    "not match an outline naming a line the output does not show" in {
      stackAndQueue should not(
        showLines(
          """A Stack
            |  - peeks""".stripExpectedMargin
        )
      )
    }

    "not match an output showing a named line more often than the outline does" in {
      outputOf(
        """[core.test]
          |  StackSuite:
          |    A Stack
          |      - pops
          |    A Stack
          |      - pops"""
      ) should not(
        showLines(
          """A Stack
            |  - pops""".stripExpectedMargin
        )
      )
    }

    "fail on an outline that names no line" in {
      a[TestFailedException] should be thrownBy showLines("")
    }
  }
}
