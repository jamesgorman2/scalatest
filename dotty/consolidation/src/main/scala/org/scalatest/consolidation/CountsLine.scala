package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.tools.AnsiColor
import org.scalatest.tools.AnsiCyan
import org.scalatest.tools.AnsiGreen
import org.scalatest.tools.AnsiRed
import org.scalatest.tools.AnsiYellow

/** The line that gives how many suites and tests are expected, how many of each have ended, and how those ended. */
private[scalatest] object CountsLine {

  /** The consolidation can still be open. Adjacent segments have different colours. */
  def of(consolidation: ConsolidatedTestResultState): Vector[Segment] = {
    val counts = SuiteAndTestCounts.of(consolidation)
    withEqualColoursJoined(suiteSegments(counts) ++ (cyan(". ") +: testSegments(counts)))
  }

  // When Mill adds its prefix to a line, it removes each colour sequence that repeats the current colour. Joining leaves
  // none to remove, so the line has the same colour sequences on Mill's console as in a file. Only its resets differ.
  private def withEqualColoursJoined(segments: Vector[Segment]): Vector[Segment] =
    segments.foldLeft(Vector.empty[Segment]) {
      case (before :+ last, next) if last.colour == next.colour => before :+ last.copy(text = last.text + next.text)
      case (before, next)                                       => before :+ next
    }

  private def suiteSegments(counts: SuiteAndTestCounts): Vector[Segment] =
    segments("Suites", counts.suitesEnded, counts.suitesExpected, counts.moreSuitesExpected)(
      (counts.suitesSucceeded, "succeeded", AnsiGreen),
      (counts.suitesFailed, "failed", AnsiRed),
      (counts.suitesAborted, "aborted", AnsiRed)
    )

  private def testSegments(counts: SuiteAndTestCounts): Vector[Segment] =
    segments("Tests", counts.testsEnded, counts.testsExpected, counts.moreTestsExpected)(
      (counts.testsSucceeded, "succeeded", AnsiGreen),
      (counts.testsFailed, "failed", AnsiRed),
      (counts.testsCanceled, "canceled", AnsiYellow),
      (counts.testsIgnored, "ignored", AnsiYellow),
      (counts.testsPending, "pending", AnsiYellow)
    )

  private def segments(label: String, ended: Int, expected: Int, moreExpected: Boolean)(endings: (Int, String, AnsiColor)*): Vector[Segment] = {
    val shownEndings = endings.toVector.collect { case (count, ending, colour) if count > 0 => Segment(s"$count $ending", colour) }
    val separators = ": " +: Vector.fill(shownEndings.size)(", ")
    val mark = if (moreExpected) "+" else ""
    cyan(s"$label: $ended/$expected$mark") +: separators.zip(shownEndings).flatMap((separator, ending) => Vector(cyan(separator), ending))
  }

  private def cyan(text: String): Segment = Segment(text, AnsiCyan)
}
