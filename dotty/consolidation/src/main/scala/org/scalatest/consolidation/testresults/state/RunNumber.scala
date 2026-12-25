package org.scalatest.consolidation.testresults.state

opaque type RunNumber = Int

object RunNumber {

  private[consolidation] def apply(value: Int): RunNumber = value

  extension (number: RunNumber) {
    def value: Int = number
  }
}
