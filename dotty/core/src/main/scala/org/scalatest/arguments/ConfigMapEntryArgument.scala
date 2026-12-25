package org.scalatest.arguments

import org.scalatest.arguments.ConfigMapEntryArgument.Parser.flag

case class ConfigMapEntryArgument(values: Map[String, String]) extends Argument {
  lazy val args: Seq[String] = values.toSeq.map((k, v) => s"$flag$k=$v")

  private def append(kv: (String, String)): ConfigMapEntryArgument = ConfigMapEntryArgument(values + kv)
}

object ConfigMapEntryArgument {

  def from(kv: (String, String)): ConfigMapEntryArgument = ConfigMapEntryArgument(Map(kv))

  class Parser extends PrefixMatchingParser {
    val flag: String = Parser.flag
    
    override protected def parse(value: String, followingArguments: RawArguments, parsedArguments: Arguments.Parsed): ArgumentParseResult = {
      val kv = value.split("=", 2)
      if (kv.length != 2)
        ArgumentParser.invalid(flag, Seq(value), s"A $flag arg does not contain an equals sign.")
      else if (kv(0).isEmpty)
        ArgumentParser.invalid(flag, Seq(value), "A spice arg does not have a key to the left of the equals sign.")
      else if (kv(1).isEmpty)
        ArgumentParser.invalid(flag, Seq(value), "A spice arg does not have a value to the right of the equals sign.")
      else Some(
        parsedArguments.copy(
          configMapEntryArgument = parsedArguments.configMapEntryArgument
            .map(_.append(kv(0) -> kv(1)))
            .orElse(Some(ConfigMapEntryArgument.from(kv(0) -> kv(1))))) ->
          followingArguments
      )
    }
  }

  object Parser {
    val flag: String = "-D"
  }
}
