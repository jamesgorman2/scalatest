package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

private[mill] trait JvmTestModulesDriver {

  private val jvmTestModulesOfTheBuild = mutable.LinkedHashSet.empty[ModuleName]

  def addJvmTestModules(modules: Seq[String]): Unit = jvmTestModulesOfTheBuild ++= modules.map(ModuleName(_))

  protected def jvmTestModuleOfTheBuild(module: String): ModuleName = {
    val name = ModuleName(module)
    require(jvmTestModulesOfTheBuild.contains(name), s"the build does not have the module $module")
    name
  }
}
