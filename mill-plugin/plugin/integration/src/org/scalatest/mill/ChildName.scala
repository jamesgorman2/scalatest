package org.scalatest.mill

/** The name of a child module or task of a module. */
opaque type ChildName = String

object ChildName {

  def apply(name: String): ChildName = name

  extension (name: ChildName) {
    def value: String = name
  }
}
