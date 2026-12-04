package org.scalatest.mill

/** The key under which Mill's prompt shows a task's lines, such as `1-3`, held as its `-`-separated parts. */
private[mill] opaque type PromptKey = Seq[String]

private[mill] object PromptKey {

  def apply(parts: Seq[String]): PromptKey = parts

  extension (key: PromptKey) {

    /** This key, then each key whose parts are this key's first parts, longest first: `1-3-x`, `1-3`, `1`. */
    def leadingKeys: Seq[PromptKey] = (key.length to 1 by -1).map(key.take)
  }
}
