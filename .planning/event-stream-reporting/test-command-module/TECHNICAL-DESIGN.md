# A module that sets a test command's arguments: technical design

## Summary

A `mill` command that names only a module runs that module's default task. Mill gives a module a default task only through `mill.api.DefaultTaskModule`. The test command uses Mill's `Evaluator`, which Mill gives only to an exclusive command. The test command takes its arguments as strings in its own syntax, but a test command shortcut sets them as one typed value (`SPECIFICATION-DECISIONS.md`). This design makes a test command shortcut's default task an exclusive command that converts the shortcut's typed value to the test command's arguments and runs the test command.

## Components

### Test command shortcut trait (new)

`org.scalatest.mill.TestCommandShortcut` is a public trait in the Mill plugin. A build mixes it into its own module to make that module a test command shortcut (`SPECIFICATION.md` § Scope). The requirements below that the run command be exclusive and public, and that the trait be a `DefaultTaskModule`, rest on `../research/mill-module-default-command.md` § 2.2 and § 3.2.

- **Responsibility.** The trait makes a `mill` command naming only the module run the test command with the arguments the module sets (`SPECIFICATION.md` § Acceptance criteria, Rule **A mill command naming only a test command shortcut runs the test command**).
- **Public API.** The trait has one abstract member, which the build defines to return the shortcut's argument value (§ Argument value). The member is a plain method, not a task.
- **Run command.** The trait declares one command, the *run command*: a `Task.Command(exclusive = true)` whose only parameter is the `Evaluator`. Without `exclusive = true`, the test command fails at its first use of the `Evaluator`.
  - The file that declares the run command imports `mill.util.TokenReaders.millEvaluatorTokenReader`. Without that import, the build root's `Discover` finds no reader for the `Evaluator` parameter, and the build fails to compile (`.docs/learnings/mill-build-tooling.md`, the learning of 2026-11-14 on `mainargs.TokensReader[mill.api.Evaluator]`).
  - The run command is public, because the build root's `Discover` leaves out a private or qualified-private command, and Mill then cannot resolve the module's default task.
  - `mill __.<name>` runs every task called `<name>` in the build. The run command therefore does not share a name with any task of Mill's own modules, so that a selector such as `mill __.compile` does not run the test command (`SPECIFICATION.md` AC-005).
  - The run command takes no parameter that reads a token from the command line. Mill therefore refuses, before the run command starts, any argument given after the module's name (`SPECIFICATION.md` AC-006).
  - The run command's body converts the shortcut's argument value to the test command's arguments (§ Argument value), then hands the `Evaluator`, its own task context from `Task.ctx` and those arguments to `TestCommand.run`, as `TestCommandModule.test` does. The body holds no other logic.
  - `TestCommand.run` puts the module folders in the folder `modules` beside the `dest` folder of the task context it is given. Because the run command passes its own task context, the module folders land under the shortcut's own folder in Mill's output folder, as `SPECIFICATION.md` § Scope requires, with no change to the test command.
- **Default task.** The trait extends `mill.api.DefaultTaskModule`, and its `defaultTask()` returns the run command's name. Without `DefaultTaskModule`, `mill <module>` finds no task to run.
  - A test command shortcut is meant to be a module that is not a test module, but Scala's types cannot exclude a test module from the modules that mix in the trait. A test module is itself a `DefaultTaskModule`, whose default task is `testForked`.
  - The trait's `defaultTask()` is therefore final. In every module that mixes in the trait, the default task is the run command. A test module trait mixed in after this trait, such as `ScalaTests`, would override a final member, so the build fails to compile.
- **Mill API.** The trait uses `DefaultTaskModule`, `Task.Command`, `Task.ctx` and `Evaluator`, which are public in `mill.api`, and `mill.util.TokenReaders.millEvaluatorTokenReader`, which is public in `mill.util`. Mill's binary-compatibility policy covers both packages (`../research/mill-command-lifetime.md` § 7). Mill loads the trait whenever it loads the build, not only when the test command runs, so the trait itself must follow `../ARCHITECTURE-MODULES.md` § Mill plugin's rule on `@experimental`, `@internal` and `private[mill]` Mill API.
- **Boundaries.** The trait's one seam is the `mill` command line resolving a selector to the run command. A selector resolves to the run command in two ways: through the module's default task, as in `mill integrationTests`, and through a `__` selector, as in `mill __.<name>`. The seam's wiring is:
  - Mill's resolution of a module to its default task, and of a `__` selector to the tasks with that name;
  - the build root's `Discover` entry for the run command, with the reader that `millEvaluatorTokenReader` gives for the `Evaluator` parameter;
  - the `Evaluator` that Mill gives the exclusive command.

### Argument value (new)

- **Responsibility.** The argument value holds a test command shortcut's arguments as typed values (`SPECIFICATION.md` § Scope), and converts them to the test command's arguments (`SPECIFICATION.md` § Acceptance criteria, Rules **A test command shortcut's class globs and framework arguments select the tests that run** and **A test command shortcut's output arguments choose the test command's outputs**).
- **Fields.** The argument value has one field for each kind of argument that `SPECIFICATION.md` § Scope lists.
- **Conversion.** A method of the argument value returns the test command's arguments as the strings `TestCommandArguments.parse` reads (`mill-plugin/README.md` § Running the test command): the module selectors and output arguments, then the class globs after a `--`, then the framework arguments after a second `--`. The conversion handles these cases:
  - framework arguments without class globs, which give both `--` with nothing between them;
  - class globs without framework arguments, which give one `--`;
  - neither, which gives no `--`.
- **Free of Mill types.** The argument value, its conversion and their companions name no Mill or os-lib type, because the plugin's unit tests have neither on their classpath (`.docs/learnings/mill-build-tooling.md`, the learning of 2026-11-27 on `compileMvnDeps`). An in-process test therefore reaches the conversion. An in-process test also reaches `SPECIFICATION.md` AC-002 to AC-004 through the conversion and `TestCommandRun.execute`, with a test double behind `TestCommandRun`'s `TestCommandBuild` port.
