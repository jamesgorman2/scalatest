package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.ConsolidatedTest

@ConsolidatedTest
final class ConsolidatedTestModulesThatDoNotCompileSpec(refusedConsolidatedTestsCompile: => RefusedConsolidatedTestsCompile)
    extends AnyFreeSpec
    with should.Matchers
    with RefusedConsolidatedTestBuilds {

  "A build fails to compile where" - {
    "a ConsolidatedTest module has a child module named consolidated" in {
      shouldBeRefused(refusedConsolidatedTestsCompile, RefusedConsolidatedTestDefinition.ChildModuleNamedConsolidated)
    }

    "a ConsolidatedTest module has a task named consolidated" in {
      shouldBeRefused(refusedConsolidatedTestsCompile, RefusedConsolidatedTestDefinition.TaskNamedConsolidated)
    }

    "a ConsolidatedTest module mixes in a test module trait after ConsolidatedTest" in {
      shouldBeRefused(refusedConsolidatedTestsCompile, RefusedConsolidatedTestDefinition.TestModuleTraitAfterTheConsolidatedTestTrait)
    }
  }
}
