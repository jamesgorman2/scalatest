package org.scalatest.mill

import mill.api.Discover
import mill.api.Evaluator
import mill.api.ExternalModule
import mill.api.Task
import mill.util.TokenReaders.millEvaluatorTokenReader
import org.scalatest.mill.arguments.PluginArgumentParser
import org.scalatest.mill.command.ScalatestCommand

/** The entry point for running the plugin with `mill scalatest/test`. */
object ConsolidatedScalatestModule extends ExternalModule {

  def test(evaluator: Evaluator, arguments: mainargs.Leftover[String]): Task.Command[Unit] =
    Task.Command(exclusive = true) {
      ScalatestCommand.run(evaluator, Task.ctx())(PluginArgumentParser.default.parse(arguments.value))
    }

  lazy val millDiscover: Discover = Discover[this.type]
}
