package org.scalatest.mill

/** The key under which Mill's prompt shows a task's lines, such as `1-3`, held as its `-`-separated parts. */
opaque type PromptKey = Seq[String]

object PromptKey {

  def apply(parts: Seq[String]): PromptKey = parts

  extension (key: PromptKey) {

    def parts: Seq[String] = key

    /** This key, then each of its prefixes, longest first: for `1-3-x`, `1-3-x`, `1-3`, `1`. */
    def leadingKeys: Seq[PromptKey] = (key.length to 1 by -1).map(key.take)
  }
}
