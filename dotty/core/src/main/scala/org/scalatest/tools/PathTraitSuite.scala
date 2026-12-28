package org.scalatest.tools

import org.scalatest.Suite

// ScalaTest runs all the tests of a path trait's suite when the suite's structure is read, so before the suite starts.
private[scalatest] final case class PathTraitSuite(instance: Suite, table: SuiteNodeTable)

private[scalatest] object PathTraitSuite {

  // `table` is the one made from `structure`, so the two have the same nested suites in the same order.
  def nestedIn(structure: SuiteStructure, table: SuiteNodeTable): List[PathTraitSuite] =
    structure.nestedSuites.zip(table.nestedSuites).flatMap { (nested, nestedTable) =>
      val ranTests = nested.instance.hasUnreportedTestResults && SuiteStructure.testsIn(nested.scopesAndTests).nonEmpty
      // Recurses no deeper than reading the structure did.
      Option.when(ranTests)(PathTraitSuite(nested.instance, nestedTable)).toList ++ nestedIn(nested, nestedTable)
    }
}
