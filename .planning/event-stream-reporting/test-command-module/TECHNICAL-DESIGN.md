# A module that sets a test command's arguments: technical design

## Summary

A `mill` command that names only a module runs that module's default task, and Mill gives a module a default task only through `mill.api.DefaultTaskModule`. The test command uses Mill's `Evaluator`, which Mill gives only to an exclusive command. This design makes a test command module's default task an exclusive command that runs the test command. `../research/mill-module-default-command.md` § Short answer shows this route working at Mill 1.3.1, and failing without either part.

## Components

### Test command module trait (new)

The trait is public, sits in the Mill plugin, and is what a build mixes into its own module to make that module a test command module (`SPECIFICATION.md` § Scope).

- **Responsibility.** The trait makes a `mill` command naming only the module run the test command with the arguments the module sets (`SPECIFICATION.md` § Acceptance criteria, Rule **A mill command naming only a test command module runs the test command**).
- **Default task.** The trait extends `mill.api.DefaultTaskModule`, and its `defaultTask()` returns the name of the trait's run command. A module without `DefaultTaskModule` fails `mill <module>` with `Cannot find default task to evaluate for module <module>`.
- **Run command.** The trait declares one command, `Task.Command(exclusive = true)`, whose only parameter is the `Evaluator`. A command without `exclusive = true` runs, but the test command then fails at its first use of the `Evaluator` with `No evaluator available here; Evaluator is only available in exclusive commands`.
  - The run command is public. The build root's `Discover` leaves out a private or qualified-private command, such as one marked `private[mill]` as the plugin's other members are. Mill then fails `mill <module>` with `Cannot resolve default task '<name>' of module '<module>'`.
  - The run command is not named `test` (`SPECIFICATION.md` AC-005, under Rule **Mill's test tasks do not run a test command module's test command**). `mill __.test` reaches every task named `test` in the build, so a run command named `test` would run the test command. A `__` selector reaches a task of any other name the same way, so the run command's name is not the name of any task that Mill's own modules define.
  - The run command's body hands the `Evaluator`, its own task context and the module's arguments to the test command, as `TestCommandModule.test` does. The body holds no other logic, so the behaviour of AC-002 to AC-004 stays in the test command, where an in-process test reaches it.
- **Mill API.** The trait uses only `DefaultTaskModule`, `Task.Command` and `Evaluator`, which are public in `mill.api` and covered by Mill's binary-compatibility policy. A build loads the trait whenever the build loads, not only when the test command runs, so the trait itself must keep `../ARCHITECTURE-MODULES.md` § Mill plugin's rule on `@experimental`, `@internal` and `private[mill]` Mill API.
- **Boundaries.** The trait's one seam is the `mill` command line reaching the run command through the module's default task. The seam's wiring is Mill's resolution of the module to its default task, the build root's `Discover` entry for the run command, and the `Evaluator` that Mill gives the exclusive command.
