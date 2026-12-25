package org.scalatest.mill

private[mill] trait ScalatestTestDriver {

  def startScalatestTestOn(modules: Seq[String]): Unit
}
