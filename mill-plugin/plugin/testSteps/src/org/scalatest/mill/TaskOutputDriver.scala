package org.scalatest.mill

// Compiled into `plugin.test`, whose run-time classpath does not hold any of the Mill classes that
// `plugin.millTest`'s drivers use, so this does not name a Mill type.
private[mill] trait TaskOutputDriver extends MillsConsoleDriver {

  def openConsolidationOn(module: String): Unit

  def compilingWrites(module: String, lines: Seq[String]): Unit
}
