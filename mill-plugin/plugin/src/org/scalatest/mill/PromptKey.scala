package org.scalatest.mill

/** The key under which Mill's prompt shows a task's lines, such as `1-3`, held as its `-`-separated parts. */
private[mill] opaque type PromptKey = Seq[String]

private[mill] object PromptKey {

  def apply(parts: Seq[String]): PromptKey = parts

  extension (key: PromptKey) {
    def parts: Seq[String] = key
  }
}
