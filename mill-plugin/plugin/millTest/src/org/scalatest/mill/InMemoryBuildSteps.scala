package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait InMemoryBuildSteps { this: GivenWhenThen & should.Matchers =>

  protected def whenATestFails(build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    When(s"a test of `${ module.name.value }` fails")
    build.failFirstTest(module.name)
  }

  protected def theTestsShouldNotStart(keyword: String => Unit, build: InMemoryBuild, module: InMemoryTestModule): Unit = {
    keyword(s"the tests of `${ module.name.value }` should not start")
    build.finish()
    build.selectedModule(module.name).testClassesStarted shouldBe empty
  }
}
