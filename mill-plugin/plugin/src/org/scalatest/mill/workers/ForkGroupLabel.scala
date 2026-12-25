package org.scalatest.mill.workers

private[mill] opaque type ForkGroupLabel = String

private[mill] object ForkGroupLabel {

  // Mill 1.3.1's `testForked` gives each fork group this label.
  def of(index: Int, count: Int): ForkGroupLabel = PaddedIndex.of(index, count)

  extension (label: ForkGroupLabel) {
    def value: String = label
  }
}
