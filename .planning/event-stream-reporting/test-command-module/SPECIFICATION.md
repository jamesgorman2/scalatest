# A module that sets a test command's arguments

Scale: feature.

## Summary

A build's groups of tests, such as its integration tests or its performance tests, are each a set of test modules and the tests chosen within them by class and by tag. Without this feature, the user gives the test command the module selectors, class globs and framework arguments of a group of tests on every `mill` command. The user, not the build, therefore has to know what makes up each group.

## Plan

[Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. This specification's § Epic coverage lists the acceptance criteria that address each epic requirement.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — why a build gives a test command shortcut its arguments as one typed value, why each test command shortcut keeps its own module folders, and why a later call of some methods replaces the earlier call.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the argument value is built and converted, and how a test command shortcut's default task runs the test command.
- [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) — why `select` expands a module reference in the build's own code, and why the argument value converts to strings that the test command parses.

## Scope

- A *test command shortcut* is a module that a build defines to set a test command's arguments. A `mill` command naming only a test command shortcut runs the test command with the arguments the shortcut sets.
- The test command treats the arguments a test command shortcut sets as it treats the arguments given to `mill scalatest/test`, including the arguments it refuses (`mill-plugin/README.md` § Running the test command), such as a thread count below 1, a `-D` entry with an empty key, two `-f` that name one file, as `.f(J).f(J.c)` do, or a module selector that resolves to no test module.
- A build gives a test command shortcut its arguments as one value, written as a chain of calls that starts at `Scalatest.Consolidation.select`, such as `Scalatest.Consolidation.select(core.it).n("samples.Slow").f(J, "reports/integration.json")`. Each call returns a new value, and the value it is called on is unchanged.
- Each call names the argument it sets, and takes the argument's values as typed values, not as strings in the test command's syntax. For example, `.n("samples.Slow")` sets the framework argument that selects the tests tagged `samples.Slow`, which `mill scalatest/test` takes as the strings `-n samples.Slow`.
- The value holds four kinds of argument:
  - **Module selectors.** `select` takes one or more test modules as references in the build's code, such as `core.it`, `foo("2.13").test` for the cross module `foo` at `2.13`, or, in `build.mill`, `build.util.it` for the module `it` in the folder `util`. `select` also takes one or more module selectors as strings, such as `select("__.it")`. The chain's first `select` takes at least one module or module selector.
  - **Output arguments.** `.o` sets the `-o`, and `.f` an `-f`. Each takes the argument's output letters and characters as one value: `H`, `P` or `J` for one output letter, or `P.H` or `H.P` for `H` with `P`, followed by its formatting and filtering characters as members, in any order, such as `P.H.w` or `J.c`. `Scalatest.Consolidation` holds `H`, `P` and `J`.
    - `w` follows any output letters but `J`. `d` follows output letters that hold `H`. A filtering character follows any output letters but `P` alone.
    - `.o` takes `H`, `P`, or `H` with `P`. `.o()` sets an `-o` with no output letter. A chain without `.o` sets no `-o`.
    - `.f` takes `J`, `H`, `P`, or `H` with `P`, then a path, such as `.f(J.c, "reports/integration.json")`. `.fileReporter` takes the path first, such as `.fileReporter("reports/integration.json", J.c)`. A path is a `String`, an `os.Path` or an `os.SubPath`. A relative path resolves against the workspace root.
    - `.f` without a path takes `J`, `H`, or `H` with `P`, and names the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the shortcut's own folder in Mill's output folder, such as `out/integrationTests/consolidated.json` for the shortcut `integrationTests`.
  - **Class globs.** `.classes` sets class globs, such as `.classes("samples.LedgerWrite*")`.
  - **Framework arguments.** Each flag that the test command passes on has a method named for the flag, and an alias with the name ScalaTest's `Runner` gives the flag's setting.
- Each argument is set by these methods:

  | Argument         | Method     | Alias                 | Takes                                         | A later call                                         |
  |------------------|------------|-----------------------|-----------------------------------------------|------------------------------------------------------|
  | module selectors | `select`   |                       | one or more test modules, or `String`s        | adds                                                 |
  | `-o`             | `.o`       | `.stdoutReporter`     | output letters and characters, or nothing     | replaces the earlier call                            |
  | `-f`             | `.f`       | `.fileReporter`       | output letters and characters, and a path     | adds                                                 |
  | class globs      | `.classes` |                       | one or more `String`s                         | adds                                                 |
  | `-D`             | `.D`       | `.config`             | one or more pairs of `String`s, key and value | adds; an entry replaces an earlier entry for its key |
  | `-n`             | `.n`       | `.includeTags`        | a `String`                                    | adds                                                 |
  | `-l`             | `.l`       | `.excludeTags`        | a `String`                                    | adds                                                 |
  | `-P`             | `.P`       | `.parallel`           | an `Int`, the thread count                    | replaces the earlier call                            |
  | `-m`             | `.m`       | `.membersOnly`        | a `String`                                    | adds                                                 |
  | `-w`             | `.w`       | `.wildcard`           | a `String`                                    | adds                                                 |
  | `-t`             | `.t`       | `.testName`           | a `String`                                    | adds                                                 |
  | `-z`             | `.z`       | `.testNameSubstring`  | a `String`                                    | adds                                                 |
  | `-F`             | `.F`       | `.spanScaleFactor`    | a `Double`                                    | replaces the earlier call                            |
  | `-T`             | `.T`       | `.testSortingTimeout` | a `Double`                                    | replaces the earlier call                            |
  | `-S`             | `.S`       | `.seed`               | a `Long`                                      | replaces the earlier call                            |
  | `-W`             | `.W`       | `.slowpokeDetection`  | two `Int`s                                    | replaces the earlier call                            |

  A method and its alias are one method: a call to `.parallel` replaces an earlier call to `.P`.
- A chain does not compile where it gives:
  - output letters that the method does not take, such as `.o(J)`, or that cannot be combined, such as `J.H`;
  - a character that its output letters do not take, such as `J.w`;
  - a method for a flag that the test command does not pass on, such as `.R`;
  - a value of the wrong type, such as `.P("4")`;
  - a module that is not a test module, such as `select(core)`.
- The test command that a test command shortcut runs keeps its module folders in the folder `modules` under the shortcut's own folder in Mill's output folder, such as `out/integrationTests/modules/core.it` for the module `core.it` under the shortcut `integrationTests`. The test command that `mill scalatest/test` runs does not move its module folders.
- `mill-plugin/README.md` states:
  - how a build defines a test command shortcut and sets its arguments, and how a user runs one;
  - in § The module folder, where the test command keeps its module folders when a test command shortcut runs it and when `mill scalatest/test` runs it, and that a test command shortcut must not have a child module named `modules`;
  - in § Adding the plugin to a build, that a build defining a test command shortcut names the plugin in that shortcut's definition.

### Out of scope

- Arguments given on the `mill` command that names a test command shortcut, added to the arguments the shortcut sets.
- Setting `--halt-on-failure`. The test command does not take `--halt-on-failure` yet.
- Compile errors of the plugin's own. A chain that does not compile fails with the compiler's own error, such as that `H` is not a member of `J`.

## Acceptance criteria

```gherkin
Feature: Test command arguments set by a module

  Rule: A mill command naming only a test command shortcut runs the test command

    Background:
      Given the build has the test modules `core.test`, `core.it` and `util.it`
      And the test command shortcut `integrationTests` sets the module selectors `core.it` and `util.it`

    Scenario: AC-001 A mill command naming only a test command shortcut runs the tests of the modules its module selectors select
      Given no test module's definition names the plugin
      When Priya runs `mill integrationTests`
      Then the consolidated output should show the modules `core.it` and `util.it`
      But the consolidated output should not show the module `core.test`

    Scenario: AC-006 A mill command naming a test command shortcut with a further argument fails
      When Priya runs `mill integrationTests core.test`
      Then the mill command should fail
      But no tests should run

  Rule: A test command shortcut's class globs and framework arguments select the tests that run

    Background:
      Given the test module `core.it` holds these tests:
        | suite                   | test              | tag            |
        | `samples.LedgerWriteIt` | writes the ledger | `samples.Slow` |
        | `samples.LedgerReadIt`  | reads the ledger  |                |
      And the test command shortcut `integrationTests` sets the module selector `core.it`

    Scenario: AC-002 A framework argument set by a test command shortcut selects the tagged tests
      Given `integrationTests` sets a framework argument that selects the tests tagged `samples.Slow`
      When Priya runs the test command shortcut `integrationTests`
      Then the consolidated output should show the test `writes the ledger`
      But the consolidated output should not show the test `reads the ledger`

    Scenario: AC-003 Class globs set by a test command shortcut select the test classes that run
      Given `integrationTests` sets the class glob `samples.LedgerWrite*`
      When Priya runs the test command shortcut `integrationTests`
      Then the consolidated output should show the suite `samples.LedgerWriteIt`
      But the consolidated output should not show the suite `samples.LedgerReadIt`

  Rule: A test command shortcut's output arguments choose the test command's outputs

    Background:
      Given the build has the test module `core.it`
      And the test command shortcut `integrationTests` sets the module selector `core.it`

    Scenario: AC-004 An output argument set by a test command shortcut writes the output it names
      Given `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs the test command shortcut `integrationTests`
      Then `reports/integration.json` should hold the JSON output of the tests of `core.it`

    Scenario: AC-007 An output argument set by a test command shortcut without a path writes its output in the shortcut's own folder
      Given `integrationTests` sets an output argument that writes JSON output without naming its file
      When Priya runs the test command shortcut `integrationTests`
      Then `out/integrationTests/consolidated.json` should hold the JSON output of the tests of `core.it`

  Rule: Mill's test tasks do not run a test command shortcut's test command

    Scenario: AC-005 Mill's test tasks, run across the build, leave a test command shortcut's output unwritten
      Given the build has the test module `core.it`
      And the test command shortcut `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs `mill __.test`
      Then Mill should run the tests of `core.it`
      But `reports/integration.json` should not exist
```

### Epic coverage

| Epic requirement | Covered by                                     |
|------------------|------------------------------------------------|
| R-126            | AC-001, AC-002, AC-003, AC-004, AC-006, AC-007 |
| R-055            | AC-001, AC-002, AC-003                         |
| R-092            | AC-001                                         |
