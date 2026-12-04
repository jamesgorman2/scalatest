package org.scalatest.mill

/** The label that Mill's prompt shows for a task, such as `app.test.compile`. */
private[mill] opaque type TaskLabel = String

private[mill] object TaskLabel {

  def apply(value: String): TaskLabel = value

  extension (label: TaskLabel) {
    def value: String = label
  }
}
