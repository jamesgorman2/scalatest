package org.scalatest.tools

import org.scalatest.Suite

// Reading the structure of a path trait's suite runs all its tests, so the tests run before the suite starts.
private[scalatest] final case class PathTraitSuite(instance: Suite, table: SuiteNodeTable)

private[scalatest] object PathTraitSuite {

  // `table` must be the table made from `structure`, so that both list the nested suites in the same order.
  def nestedIn(structure: SuiteStructure, table: SuiteNodeTable): List[PathTraitSuite] =
    structure.nestedSuites.zip(table.nestedSuites).flatMap { (nested, nestedTable) =>
      val hasResults = nested.instance.hasUnreportedTestResults && SuiteStructure.testsIn(nested.scopesAndTests).nonEmpty
      // This cannot overflow the stack, because reading the structure used the same depth of recursion.
      Option.when(hasResults)(PathTraitSuite(nested.instance, nestedTable)).toList ++ nestedIn(nested, nestedTable)
    }
}
