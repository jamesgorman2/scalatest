package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait JvmTestModulesSteps { this: GivenWhenThen & should.Matchers =>

  protected def theBuildHasTheJvmTestModules(keyword: String => Unit, addJvmTestModules: Seq[String] => Unit, modules: String*): Unit = {
    keyword(s"the build has the JVM test module${ if (modules.size == 1) "" else "s" } ${ JvmTestModulesSteps.named(modules) }")
    addJvmTestModules(modules)
  }
}

private[mill] object JvmTestModulesSteps {

  def named(modules: Seq[String]): String = EnglishList.of(modules.map(module => s"`$module`"))
}
