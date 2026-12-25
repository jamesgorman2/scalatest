package org.scalatest.arguments

/**
 * Accepts `flag` and drops it with up to `valueCount` of the arguments that follow it, whatever they are.
 */
class IgnoredFlagParser(val flag: String, valueCount: Int) extends FlagMatchingParser {

  override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
    Some(parsedArguments -> followingArguments.drop(valueCount))
}
