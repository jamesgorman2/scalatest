package org.scalatest.mill.output.tasks

/** The label that Mill's prompt shows for a task, such as `app.test.compile`. */
opaque type TaskLabel = String

object TaskLabel {

  def apply(value: String): TaskLabel = value

  extension (label: TaskLabel) {
    def value: String = label
  }
}
