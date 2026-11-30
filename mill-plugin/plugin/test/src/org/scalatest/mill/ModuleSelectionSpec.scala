package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleSelectionSpec extends AnyWordSpec with should.Matchers {

  import ModuleSelectionSpec.*

  "A module selection" when {
    "given no module selector" should {
      "fail as having no module selector" in {
        ModuleSelection.from(Nil, resolving(Map.empty)) shouldBe Left(TestCommandFailure.NoModuleSelector)
      }
    }

    "a selector resolves only to modules that are not test modules" should {
      "fail, naming the selector as resolving to no test module" in {
        val selection = ModuleSelection.from(selectors("util"), resolving(Map("util" -> Right(Seq(module("util"))))))
        selection shouldBe Left(TestCommandFailure.ModuleSelectorsWithNoTestModule(Seq(ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("util")))))
      }
    }

    "a selector resolves to no module" should {
      "fail with the build's error for that selector" in {
        val selection = ModuleSelection.from(selectors("missing"), resolving(Map("missing" -> Left("Cannot resolve missing"))))
        selection shouldBe Left(
          TestCommandFailure.ModuleSelectorsWithNoTestModule(Seq(ModuleSelectorFailure.Unresolved(ModuleSelectorArgument("missing"), "Cannot resolve missing")))
        )
      }
    }

    "some selectors fail and others resolve to test modules" should {
      "fail as a whole, naming every failing selector in the order given" in {
        val selection = ModuleSelection.from(
          selectors("util", "core", "missing"),
          resolving(Map("util" -> Right(Seq(module("util"))), "core" -> Right(Seq(testModule("core.test"))), "missing" -> Left("Cannot resolve missing")))
        )
        selection shouldBe Left(
          TestCommandFailure.ModuleSelectorsWithNoTestModule(
            Seq(
              ModuleSelectorFailure.NoTestModule(ModuleSelectorArgument("util")),
              ModuleSelectorFailure.Unresolved(ModuleSelectorArgument("missing"), "Cannot resolve missing")
            )
          )
        )
      }
    }

    "a selector resolves to test modules and other modules" should {
      "select only the test modules" in {
        val selection = ModuleSelection.from(selectors("__"), resolving(Map("__" -> Right(Seq(module("core"), testModule("core.test"))))))
        selection.map(_.modules) shouldBe Right(Seq(SelectedModule("core.test", ModuleName("core.test"), isJvm = true)))
      }
    }

    "selectors resolve to test modules more than once and out of order" should {
      val resolved = resolving(
        Map(
          "b" -> Right(Seq(testModule("util.test"), testModule("core.test"), testModule("util.test"))),
          "a" -> Right(Seq(testModule("core.test"), testModule("api.test")))
        )
      )

      "select each module once, sorted by name" in {
        val selection = ModuleSelection.from(selectors("b", "a"), resolved)
        selection.map(_.modules.map(_.name)) shouldBe Right(Seq(ModuleName("api.test"), ModuleName("core.test"), ModuleName("util.test")))
      }

      "resolve each selector, in the order given, to its modules once each, sorted by name" in {
        val selection = ModuleSelection.from(selectors("b", "a"), resolved)
        selection.map(_.moduleSelectors) shouldBe Right(
          Seq(
            ModuleSelector("b", Vector(ModuleName("core.test"), ModuleName("util.test"))),
            ModuleSelector("a", Vector(ModuleName("api.test"), ModuleName("core.test")))
          )
        )
      }
    }
  }
}

private object ModuleSelectionSpec {

  def selectors(texts: String*): Seq[ModuleSelectorArgument] = texts.map(ModuleSelectorArgument(_))

  def resolving(modulesBySelector: Map[String, Either[String, Seq[ResolvedModule[String]]]]): ModuleSelectorArgument => Either[String, Seq[ResolvedModule[String]]] =
    selector => modulesBySelector(selector.text)

  def module(name: String): ResolvedModule[String] = ResolvedModule(ModuleName(name), testModule = None, isJvm = true)

  /** A test module whose handle is its name. */
  def testModule(name: String): ResolvedModule[String] = ResolvedModule(ModuleName(name), testModule = Some(name), isJvm = true)
}
