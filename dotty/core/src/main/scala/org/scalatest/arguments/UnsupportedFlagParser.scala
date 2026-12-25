package org.scalatest.arguments

class UnsupportedFlagParser(val flag: String, message: String) extends FlagMatchingParser {

  override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
    ArgumentParser.invalid(flag, Seq.empty, message)
}

/**
 * `messageFor` is given the whole argument, the flag and the characters written onto it.
 */
class UnsupportedFlagPrefixParser(val flag: String, messageFor: String => String) extends PrefixMatchingParser {

  def this(flag: String, message: String) = this(flag, (_: String) => message)

  override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
    ArgumentParser.invalid(flag, Seq.empty, messageFor(flag + value))
}
