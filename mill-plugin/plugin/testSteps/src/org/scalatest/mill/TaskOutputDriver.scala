package org.scalatest.mill

// Compiled into `plugin.test`, whose classpath has none of the Mill classes that `plugin.millTest`'s drivers use, so
// this names no Mill type.
private[mill] trait TaskOutputDriver {

  def addJvmTestModules(modules: Seq[String]): Unit

  def openConsolidationOn(module: String): Unit

  def compilingWrites(module: String, lines: Seq[String]): Unit

  def millsConsoleLines: Seq[String]
}
