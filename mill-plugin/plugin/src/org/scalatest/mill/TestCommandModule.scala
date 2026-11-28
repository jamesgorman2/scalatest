package org.scalatest.mill

import java.time.Instant
import mill.api.Discover
import mill.api.Evaluator
import mill.api.ExternalModule
import mill.api.Task
import mill.util.TokenReaders.millEvaluatorTokenReader

/** Nothing in a build refers to this module: `mill scalatest/test` reaches it. */
object TestCommandModule extends ExternalModule {

  /**
   * Runs the tests of every JVM test module the module selectors resolve to, each once. Writes their human-readable
   * output to stdout unless an `-o` without `H` is given, and to the file of each `-fH`. Writes their JSON output to the
   * file of each `-fJ`.
   *
   * @param arguments one or more module selectors and, in any order among them, output arguments: at most one `-o`,
   *   naming stdout, and any number of `-f`, each followed by the path of the file it names. A relative path resolves
   *   against the workspace root, and no two `-f` may name one file. An `-o` holds no output letter, `H`, `P`, or `H`
   *   with `P`; one holding `H` writes the human-readable output to stdout, and any other writes nothing there. An
   *   `-f` holds `J`, `H`, `P`, or `H` with `P`. Several `-f` may be given: each holding `H` writes the human-readable
   *   output to its file, and each holding `J` writes the JSON output to its file.
   *   Each may also hold the formatting characters `w` and `d` and the filtering characters `c`, `x`, `e`, `o`, `m` and
   *   `r`, in any order and with repeats, as in `-oHwc`. Optionally `--` follows, then the arguments
   *   `mill <module>.testOnly` takes: class globs and, after a second `--`, framework arguments, as in
   *   `core.test util.test -fJ report.json -- samples.Alpha* -- -n samples.Fast`. The class globs and framework
   *   arguments apply alike to every selected module. A framework argument is ScalaTest's `-D`, `-n`, `-l`, `-P`, `-m`,
   *   `-w`, `-F`, `-T`, `-t`, `-z`, `-S` or `-W` with its values. The command fails on any other framework argument, and
   *   on any of these flags given before the first `--`, or anywhere if no `--` is given.
   */
  def test(evaluator: Evaluator, arguments: mainargs.Leftover[String]): Task.Command[Unit] =
    Task.Command(exclusive = true) {
      TestCommand.run(evaluator, arguments.value, Task.ctx(), () => Instant.now(), sys.props.get)
    }

  lazy val millDiscover: Discover = Discover[this.type]
}
