package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidationState

type ConsolidatedWriter = ConsolidationState => Unit

trait Writer {
  def print(flush: Boolean)(s: String): Unit
  def println(line: String): Unit
  def flush(): Unit
}