package org.scalatest.arguments

import org.scalatest.arguments.TagsToExcludeArgument.Parser.flag

case class TagsToExcludeArgument(tags: Set[String]) extends Argument {
  lazy val args: Seq[String] = QuotedValueList.args(flag, tags)

  private def append(newTags: Seq[String]): TagsToExcludeArgument = TagsToExcludeArgument(tags ++ newTags)
}

object TagsToExcludeArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      QuotedValueList.parse(
        flag,
        "tag",
        followingArguments,
        tags => parsedArguments.copy(tagsToExcludeArgument =
          parsedArguments.tagsToExcludeArgument.map(_.append(tags))
            .orElse(Some(TagsToExcludeArgument(tags.toSet)))
        )
      )
  }

  object Parser {
    val flag: String = "-l"
  }
}
