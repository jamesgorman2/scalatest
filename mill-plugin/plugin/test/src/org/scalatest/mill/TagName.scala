package org.scalatest.mill

/** The name of a sample test's tag, such as `samples.Slow`. */
private[mill] opaque type TagName = String

private[mill] object TagName {

  def apply(name: String): TagName = name

  extension (name: TagName) {
    def value: String = name
  }
}
