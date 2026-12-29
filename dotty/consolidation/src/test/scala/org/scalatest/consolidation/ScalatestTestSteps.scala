package org.scalatest.consolidation

import org.scalatest.Assertions
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder

private[consolidation] trait ScalatestTestSteps extends ConsolidatedRuns { this: GivenWhenThen & Assertions =>

  def givenTheBuildHasCoreTest(): ConsolidatedTestResultStateBuilder = {
    Given("the build has the JVM test module `core.test`")
    startedSelecting(Vector(ModuleSelector("core.test", Vector(module))))
  }

  def andTheRootHasAFailureAttached(consolidation: ConsolidatedTestResultStateBuilder): Unit = {
    And("the root has a failure attached")
    consolidation.addFailure("evaluator lost")
  }

  def whenScalatestTestEnds(consolidation: ConsolidatedTestResultStateBuilder, writers: ConsolidatedWriter*): Unit = {
    When("scalatest/test ends")
    consolidation.endInto(writers*)
  }
}
