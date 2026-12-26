package org.scalatest.mill.modules

import mill.api.Discover
import mill.util.TokenReaders.*
import org.scalatest.Inside
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.matchers.should
import org.scalatest.mill.SampleBuild
import org.scalatest.mill.SampleModule
import org.scalatest.mill.SampleSelectedModule
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.mill.evaluation.MillTaskEvaluator
import org.scalatest.wordspec.AnyWordSpec

final class ModuleSelectorsSpec extends AnyWordSpec with should.Matchers with Inside {

  private def select(selectors: String*): (Either[ScalatestCommandException, SelectedModules], ConsolidationStateBuilder) =
    SampleBuild.within(new BuildWithAModuleThatHoldsNoTests(_)) { build =>
      build.withEvaluator() { evaluator =>
        val consolidation = SelectedModulesConsolidation.start(Nil)
        val moduleSelectors = ModuleSelectors(
          selectors = selectors.map(ModuleSelectorArgument(_)),
          haltOnFailure = false,
          moduleResolver = MillModuleResolver.from(evaluator, SampleSelectedModule.of(_, build.workspace))
        )
        (moduleSelectors(new MillTaskEvaluator(evaluator, failFast = false), consolidation), consolidation)
      }
    }

  "Module selectors" when {
    "some do not resolve to a test module" should {
      "fail, naming each of those in the order given, with Mill's error for one that does not resolve to a module" in {
        val (selected, consolidation) = select("util", "app.test", "missing")
        inside(selected) {
          case Left(ScalatestCommandException.ModuleSelectorsWithNoTestModule(Seq(noTestModule, ModuleSelectorFailure.Unresolved(unresolved, error)))) =>
            noTestModule shouldBe ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("util"))
            unresolved shouldBe ModuleSelectorArgument("missing")
            error should startWith("Cannot resolve missing")
        }
        consolidation.state.selectors shouldBe empty
      }
    }

    "one resolves to test modules and to other modules" should {
      "give the consolidation only its test modules" in {
        val (_, consolidation) = select("{util,app.test}")
        consolidation.state.selectors shouldBe Vector(ModuleSelector("{util,app.test}", Vector(ModuleName("app.test"))))
      }
    }

    "one resolves to test modules that Mill gives in another order than by name" should {
      "give the consolidation those modules sorted by name" in {
        val (_, consolidation) = select("__.test")
        consolidation.state.selectors shouldBe
          Vector(ModuleSelector("__.test", Vector(ModuleName("app.test"), ModuleName("core-util.test"), ModuleName("core.test"))))
      }
    }

    "one resolves to a test module twice" should {
      "give the consolidation that module once" in {
        val (_, consolidation) = select("{core,core}.test")
        consolidation.state.selectors shouldBe Vector(ModuleSelector("{core,core}.test", Vector(ModuleName("core.test"))))
      }
    }
  }
}

private final class BuildWithAModuleThatHoldsNoTests(workspace: os.Path) extends SampleBuild(workspace) {

  object app extends SampleModule {
    object test extends SampleTests
  }

  object core extends SampleModule {
    object test extends SampleTests
  }

  object `core-util` extends SampleModule {
    object test extends SampleTests
  }

  object util extends SampleModule

  lazy val millDiscover: Discover = Discover[this.type]
}
