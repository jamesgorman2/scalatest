package org.scalatest.consolidation

/**
 * What a counts line says of suites or of tests.
 *
 * @param endedOfExpected how many have ended and how many are expected, such as `1/2+`
 * @param byEnding        the count for each way of ending, such as `1 failed`
 */
private[consolidation] final case class CountedNodes(endedOfExpected: String, byEnding: Vector[String]) {

  def expected: String = endedOfExpected.split('/').last
}

private[consolidation] final case class CountsLineParts(suites: CountedNodes, tests: CountedNodes)

private[consolidation] object CountsLineParts {

  def of(countsLineWithoutColour: String): CountsLineParts =
    countsLineWithoutColour match {
      case s"Suites: $suites. Tests: $tests" => CountsLineParts(countedNodesOf(suites), countedNodesOf(tests))
    }

  private def countedNodesOf(text: String): CountedNodes =
    text match {
      case s"$endedOfExpected: $endings" => CountedNodes(endedOfExpected, endings.split(", ").toVector)
      case endedOfExpected               => CountedNodes(endedOfExpected, Vector.empty)
    }
}
