package org.scalatest.mill

private[mill] opaque type ArgumentValueName = String

private[mill] object ArgumentValueName {

  def apply(name: String): ArgumentValueName = name

  extension (name: ArgumentValueName) {
    def value: String = name
  }
}
