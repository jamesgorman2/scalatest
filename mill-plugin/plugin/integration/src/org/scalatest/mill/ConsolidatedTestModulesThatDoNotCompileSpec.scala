package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.ConsolidatedTest

@ConsolidatedTest
final class ConsolidatedTestModulesThatDoNotCompileSpec(compileOfNonCompilingDefinitions: => CompileOfNonCompilingDefinitions)
    extends AnyFreeSpec
    with should.Matchers
    with NonCompilingConsolidatedTestBuilds {

  "A build fails to compile where" - {
    "a ConsolidatedTest module has a child module named consolidated" in {
      shouldFailToCompile(compileOfNonCompilingDefinitions, NonCompilingConsolidatedTestDefinition.ChildModuleNamedConsolidated)
    }

    "a ConsolidatedTest module has a task named consolidated" in {
      shouldFailToCompile(compileOfNonCompilingDefinitions, NonCompilingConsolidatedTestDefinition.TaskNamedConsolidated)
    }

    "a ConsolidatedTest module mixes in a test module trait after ConsolidatedTest" in {
      shouldFailToCompile(compileOfNonCompilingDefinitions, NonCompilingConsolidatedTestDefinition.TestModuleTraitAfterTheConsolidatedTestTrait)
    }
  }
}
