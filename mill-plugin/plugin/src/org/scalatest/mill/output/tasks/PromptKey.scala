package org.scalatest.mill.output.tasks

/** The key of a line on Mill's prompt, such as `1-3`. */
opaque type PromptKey = Seq[String]

object PromptKey {

  def apply(parts: Seq[String]): PromptKey = parts

  extension (key: PromptKey) {

    /** This key, then each of its prefixes, longest first: for `1-3-x`, `1-3-x`, `1-3`, `1`. */
    def leadingKeys: Seq[PromptKey] = (key.length to 1 by -1).map(key.take)
  }
}
