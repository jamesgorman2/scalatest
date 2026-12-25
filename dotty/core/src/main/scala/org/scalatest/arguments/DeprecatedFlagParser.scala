package org.scalatest.arguments

class DeprecatedFlagParser(flag: String, replacementFlag: String)
  extends UnsupportedFlagPrefixParser(
    flag,
    s"ERROR: $flag has been deprecated for a very long time and is no longer supported, to prepare for reusing it for a " +
      s"different purpose in the near future. Please change all uses of $flag to $replacementFlag."
  )
