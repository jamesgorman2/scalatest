package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState

type ConsolidatedWriter = ConsolidatedTestResultState => Unit

trait Writer {
  def print(flush: Boolean)(s: String): Unit
  def println(line: String): Unit
  def flush(): Unit
}