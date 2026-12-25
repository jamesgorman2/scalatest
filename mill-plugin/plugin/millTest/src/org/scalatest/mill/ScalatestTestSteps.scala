package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait ScalatestTestSteps { this: GivenWhenThen =>

  protected def priyaIsRunningScalatestTestOn(keyword: String => Unit, world: ScalatestTestDriver, modules: String*): Unit = {
    keyword(s"Priya is running `scalatest/test` on ${ JvmTestModulesSteps.named(modules) }")
    world.startScalatestTestOn(modules)
  }
}
