package org.scalatest.mill

import org.scalatest.GivenWhenThen

private[mill] trait SeveralModulesSteps extends BackgroundSteps { this: GivenWhenThen =>

  /** @param tagsOfFast the tags of each suite's test fast, which another step names */
  protected def andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1(world: ScalatestCommandWorld, tagsOfFast: Set[String] = Set.empty): Unit = {
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1()
    def withFastAndSlow(suite: String): SampleSuite = SampleSuite(suite, Seq(SampleTest("fast", tags = tagsOfFast), SampleTest("slow")))
    world.build.addTestModule("alpha.test", ScenarioTestModule(suites = Seq("Alpha1", "Alpha2").map(withFastAndSlow)))
    world.build.addTestModule("beta.test", ScenarioTestModule(suites = Seq(withFastAndSlow("Beta1"))))
  }
}
