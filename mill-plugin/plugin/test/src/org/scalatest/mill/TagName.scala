package org.scalatest.mill

private[mill] opaque type TagName = String

private[mill] object TagName {

  def apply(name: String): TagName = name

  extension (name: TagName) {
    def value: String = name
  }
}
