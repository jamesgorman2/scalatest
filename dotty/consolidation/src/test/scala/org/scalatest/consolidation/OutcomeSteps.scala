package org.scalatest.consolidation

import org.scalatest.Assertions
import org.scalatest.GivenWhenThen

private[consolidation] trait OutcomeSteps extends ConsolidatedRuns { this: GivenWhenThen & Assertions =>

  def givenTheBuildHasCoreTest(): Consolidation = {
    Given("the build has the JVM test module `core.test`")
    started(moduleSelectors = Vector(ModuleSelector("core.test", Vector(module))))
  }

  def whenTheTestCommandEnds(consolidation: Consolidation): ConsolidatedRoot = {
    When("the test command ends")
    consolidation.end()
    consolidation.root
  }
}
