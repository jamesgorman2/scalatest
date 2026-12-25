package org.scalatest.mill.modules

import org.scalatest.mill.arguments.ModuleSelectorArgument

private[mill] enum ModuleSelectorFailure {
  case NoTestModule(selector: ModuleSelectorArgument)
  case Unresolved(selector: ModuleSelectorArgument, error: String)

  def line: String =
    this match {
      case NoTestModule(selector) =>
        s"$selector does not resolve to a test module"
      case Unresolved(selector, error) =>
        s"failed to resolve $selector: $error"
    }
}
