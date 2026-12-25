package org.scalatest.consolidation

import org.scalatest.Assertions
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder

private[consolidation] trait ScalatestTestSteps extends ConsolidatedRuns { this: GivenWhenThen & Assertions =>

  def givenTheBuildHasCoreTest(): ConsolidationStateBuilder = {
    Given("the build has the JVM test module `core.test`")
    startedSelecting(Vector(ModuleSelector("core.test", Vector(module))))
  }

  def andTheRootHasAFailureAttached(consolidation: ConsolidationStateBuilder): Unit = {
    And("the root has a failure attached")
    consolidation.addFailure("evaluator lost")
  }

  def whenScalatestTestEnds(consolidation: ConsolidationStateBuilder, writers: ConsolidatedWriter*): Unit = {
    When("scalatest/test ends")
    consolidation.endInto(writers*)
  }
}
