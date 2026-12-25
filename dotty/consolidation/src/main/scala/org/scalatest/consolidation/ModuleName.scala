package org.scalatest.consolidation

/** A module's name, such as `core.test`. The module at the root of a build has an empty name. */
opaque type ModuleName = String

object ModuleName {

  def apply(value: String): ModuleName = value

  extension (name: ModuleName) {
    def value: String = name

    /** The name to show to a person. */
    def displayName: String = if (name.isEmpty) "root module" else name
  }
}
