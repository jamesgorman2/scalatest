package org.scalatest.consolidation

import org.scalatest.Assertions
import org.scalatest.GivenWhenThen

private[consolidation] trait TestCommandSteps extends ConsolidatedRuns { this: GivenWhenThen & Assertions =>

  def givenTheBuildHasCoreTest(): Consolidation = {
    Given("the build has the JVM test module `core.test`")
    started(moduleSelectors = Vector(ModuleSelector("core.test", Vector(module))))
  }

  def andTheRootHasAFailureAttached(consolidation: Consolidation): Unit = {
    And("the root has a failure attached")
    consolidation.addRootFailure("evaluator lost")
  }

  def whenTheTestCommandEnds(consolidation: Consolidation, writers: ConsolidatedWriter*): ConsolidatedRoot = {
    When("the test command ends")
    consolidation.endInto(writers*)
    consolidation.root
  }
}
