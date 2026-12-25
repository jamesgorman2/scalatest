package org.scalatest.arguments

import org.scalatest.arguments.TagsToIncludeArgument.Parser.flag

case class TagsToIncludeArgument(tags: Set[String]) extends Argument {
  lazy val args: Seq[String] = QuotedValueList.args(flag, tags)

  private def append(newTags: Seq[String]): TagsToIncludeArgument = TagsToIncludeArgument(tags ++ newTags)
}

object TagsToIncludeArgument {

  class Parser extends FlagMatchingParser {
    val flag: String = Parser.flag

    override protected def parse(followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult =
      QuotedValueList.parse(
        flag,
        "tag",
        followingArguments,
        tags => parsedArguments.copy(tagsToIncludeArgument =
          parsedArguments.tagsToIncludeArgument.map(_.append(tags))
            .orElse(Some(TagsToIncludeArgument(tags.toSet)))
        )
      )
  }

  object Parser {
    val flag: String = "-n"
  }
}
