# A module that sets the arguments of `scalatest/test`

Scale: feature.

## Summary

A build's groups of tests, such as its integration tests or its performance tests, are each a set of test modules and the tests chosen within them by class and by tag. Without this feature, the user gives `scalatest/test` the module selectors, class globs and framework arguments of a group of tests on every `mill` command. The user, not the build, therefore has to know what makes up each group.

## Plan

[Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — why a build gives a `ConsolidatedTest` module its arguments as one typed value, why each `ConsolidatedTest` module keeps its own module folders, why a later call of some methods replaces the earlier call, and why a command that takes parameters may have a name that `ConsolidatedTest` reserves.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the argument value is built and converted, how a `ConsolidatedTest` module's default task runs `scalatest/test`, and how the trait refuses a test module and the reserved names.
- [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) — why `select` expands a module reference in the build's own code, why the argument value converts to strings that `scalatest/test` parses, and why the plugin's unit tests compile against Mill's libraries.

## Scope

- A `ConsolidatedTest` module is a module of a build that extends the plugin's trait `org.scalatest.mill.ConsolidatedTest` and sets the arguments of `scalatest/test`. A `ConsolidatedTest` module's default task runs `scalatest/test` with the arguments the module sets, so a `mill` command naming only that module runs `scalatest/test` with those arguments.
- `scalatest/test` treats the arguments a `ConsolidatedTest` module sets as it treats the arguments given to `mill scalatest/test`, including the arguments `scalatest/test` refuses (`mill-plugin/README.md` § Running `scalatest/test`), such as:
  - a thread count below 1;
  - a `-D` entry with an empty key;
  - two `-f` that name one file, as `.f(J).f(J.c)` do;
  - a module selector that resolves to no test module.
- A build gives a `ConsolidatedTest` module its arguments as one value, the *argument value*, written as a chain of calls that starts at `Scalatest.Consolidation.select`, such as `Scalatest.Consolidation.select(core.it).n("samples.Slow").f(J, "reports/integration.json")`. Each call returns a new argument value, and the argument value it is called on is unchanged. Where a `ConsolidatedTest` module's argument value is a chain of calls on an argument value that the build defines elsewhere, the module *starts from* that value.
- A `ConsolidatedTest` module defines `ConsolidatedTest`'s one abstract member, `arguments`, to return the module's argument value. A build in which a test module extends `ConsolidatedTest` fails to compile.
- A build can make a cross module a `ConsolidatedTest` module by mixing `ConsolidatedTest` into the trait that each of the cross module's modules extends, such as `ModuleTests` in `object moduleTests extends Cross[ModuleTests]("core", "util")`. A `mill` command naming only one of the cross module's modules, such as `mill moduleTests[util]`, runs `scalatest/test` with the arguments that module sets.
- Each call names the argument it sets, and takes the argument's values as typed values, not as strings in the syntax of `scalatest/test`. For example, `.n("samples.Slow")` sets the framework argument that selects the tests tagged `samples.Slow`, which `mill scalatest/test` takes as the strings `-n samples.Slow`.
- The argument value holds four kinds of argument:
  - **Module selectors.** `select` takes one or more test modules as references in the build's code, such as `core.it`, `foo("3.3.8").test` for the cross module `foo` at `3.3.8`, or, in `build.mill`, `build.util.it` for the module `it` in the folder `util`. `select` also takes one or more module selectors as strings, such as `select("__.it")`. The chain's first `select` takes at least one module or module selector.
  - **Output arguments.** `.o` sets the `-o`, and `.f` an `-f`. Each takes one value holding the argument's output letters and its formatting and filtering characters. The value starts with its output letters: `H`, `P`, `J`, or `P.H` or `H.P` for `H` with `P`. Each formatting or filtering character follows the letters after a `.`, in any order, such as `P.H.w` or `J.c`. `Scalatest.Consolidation` holds `H`, `P` and `J`.
    - A chain may put `w` after any output letters except `J`.
    - A chain may put `d` only after output letters that hold `H`.
    - A chain may put a filtering character after any output letters except `P` alone.
    - `.o` takes `H`, `P`, or `H` with `P`. `.o()` sets an `-o` with no output letter. A chain without `.o` sets no `-o`.
    - `.f` takes `J`, `H`, `P`, or `H` with `P`, then a path, such as `.f(J.c, "reports/integration.json")`. A path is a `String`, an `os.Path` or an `os.SubPath`. A relative path resolves against the workspace root.
    - `.f` without a path takes `J`, `H`, or `H` with `P`. `.f` without a path names the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the `ConsolidatedTest` module's own folder in Mill's output folder, such as `out/integrationTests/consolidated.json` for the `ConsolidatedTest` module `integrationTests`.
    - `.fileReporter` takes the same values as `.f`, with the path first where it takes one, such as `.fileReporter("reports/integration.json", J.c)` or `.fileReporter(J)`.
  - **Class globs.** `.classes` sets class globs, such as `.classes("samples.LedgerWrite*")`.
  - **Framework arguments.** Each framework argument in the table below has a method named for its flag, such as `.n`. Each framework argument also has an alias, named as ScalaTest's `Runner` names the flag's setting, such as `.includeTags`.
- Each argument is set by these methods:

  | Argument         | Method     | Alias                 | Takes                                                                               | A later call                                                             |
  |------------------|------------|-----------------------|-------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
  | module selectors | `select`   |                       | one or more test modules, or `String`s                                              | adds                                                                     |
  | `-o`             | `.o`       | `.stdoutReporter`     | output letters and characters, or nothing                                           | replaces the earlier call                                                |
  | `-f`             | `.f`       | `.fileReporter`       | output letters and characters and a path, or `J`, `H`, or `H` with `P`, and no path | adds                                                                     |
  | class globs      | `.classes` |                       | one or more `String`s                                                               | adds                                                                     |
  | `-D`             | `.D`       | `.config`             | one or more pairs of `String`s, key and value                                       | adds each new key, and replaces the earlier value of a key already given |
  | `-n`             | `.n`       | `.includeTags`        | a `String`                                                                          | adds                                                                     |
  | `-l`             | `.l`       | `.excludeTags`        | a `String`                                                                          | adds                                                                     |
  | `-P`             | `.P`       | `.parallel`           | an `Int`, the thread count                                                          | replaces the earlier call                                                |
  | `-m`             | `.m`       | `.membersOnly`        | a `String`                                                                          | adds                                                                     |
  | `-w`             | `.w`       | `.wildcard`           | a `String`                                                                          | adds                                                                     |
  | `-t`             | `.t`       | `.testName`           | a `String`                                                                          | adds                                                                     |
  | `-z`             | `.z`       | `.testNameSubstring`  | a `String`                                                                          | adds                                                                     |
  | `-F`             | `.F`       | `.spanScaleFactor`    | a `Double`                                                                          | replaces the earlier call                                                |
  | `-T`             | `.T`       | `.testSortingTimeout` | a `Double`                                                                          | replaces the earlier call                                                |
  | `-S`             | `.S`       | `.seed`               | a `Long`                                                                            | replaces the earlier call                                                |
  | `-W`             | `.W`       | `.slowpokeDetection`  | two `Int`s                                                                          | replaces the earlier call                                                |

  A method and its alias are one method: a call to `.parallel` replaces an earlier call to `.P`.
- A chain does not compile where it gives:
  - output letters that the method does not take, such as `.o(J)`, or that cannot be combined, such as `J.H`;
  - a character that its output letters do not take, such as `J.w`;
  - a module that is not a test module, such as `select(core)`.
- `scalatest/test` run by a `ConsolidatedTest` module keeps its module folders in the folder `modules` under the `ConsolidatedTest` module's own folder in Mill's output folder, such as `out/integrationTests/modules/core.it` for the test module `core.it` under the `ConsolidatedTest` module `integrationTests`. `mill scalatest/test` does not move its module folders.
- `ConsolidatedTest` reserves the names `modules` and `consolidated`.
  - A build fails to compile where a `ConsolidatedTest` module has a child module, a task that is not a command, or a command without parameters, named `modules` or `consolidated`.
  - A build compiles where a `ConsolidatedTest` module has a command named `modules` or `consolidated` that takes parameters, such as `def consolidated(x: String) = Task.Command {…}`.
- `mill-plugin/README.md` states:
  - in § `ConsolidatedTest` modules, how a build defines a `ConsolidatedTest` module and sets its arguments, and how a user runs one, for a module and for a cross module;
  - that a `ConsolidatedTest` module cannot have a child module, a task that is not a command, or a command without parameters, named `modules` or `consolidated`;
  - that a build compiles where a `ConsolidatedTest` module has a command named `consolidated` that takes parameters, and that Mill writes that command's result to the file that an `-f` for `J` without a path writes;
  - in § Running `scalatest/test`, how a user runs `scalatest/test` and the arguments it refuses;
  - in § The module folder, where `scalatest/test` keeps its module folders when a `ConsolidatedTest` module runs it and when `mill scalatest/test` runs it;
  - in § Adding the plugin to a build:
    - that a build names the plugin only in the header of its `build.mill`, which adds the plugin, and in the build's code for its `ConsolidatedTest` modules, such as a `ConsolidatedTest` module's definition or an argument value that a `ConsolidatedTest` module starts from;
    - that no test module's definition needs to name the plugin.

### Out of scope

- Arguments given on the `mill` command that names a `ConsolidatedTest` module, added to the arguments the module sets.
- Setting `--halt-on-failure`. `scalatest/test` does not take `--halt-on-failure` yet.
- Compile error messages written by the plugin. A chain that does not compile fails with the compiler's own error, such as that `H` is not a member of `J`.

## Acceptance criteria

```gherkin
Feature: Arguments of `scalatest/test` set by a module

  Rule: A mill command naming only a `ConsolidatedTest` module runs `scalatest/test`

    Background:
      Given the build has the test modules `core.test`, `core.it` and `util.it`
      And the `ConsolidatedTest` module `integrationTests` sets the module selectors `core.it` and `util.it`

    Scenario: AC-001 A mill command naming only a `ConsolidatedTest` module runs the tests of the modules its module selectors select
      Given no test module's definition names the plugin
      When Priya runs `mill integrationTests`
      Then the consolidated output should show the modules `core.it` and `util.it`
      But the consolidated output should not show the module `core.test`

    Scenario: AC-006 A mill command naming a `ConsolidatedTest` module with a further argument fails
      When Priya runs `mill integrationTests core.test`
      Then the mill command should fail
      But no tests should run

  Rule: A `ConsolidatedTest` module's class globs and framework arguments select the tests that run

    Background:
      Given the test module `core.it` holds these tests:
        | suite                   | test              | tag            |
        | `samples.LedgerWriteIt` | writes the ledger | `samples.Slow` |
        | `samples.LedgerReadIt`  | reads the ledger  |                |
      And the `ConsolidatedTest` module `integrationTests` sets the module selector `core.it`

    Scenario: AC-002 A framework argument set by a `ConsolidatedTest` module selects the tagged tests
      Given `integrationTests` sets a framework argument that selects the tests tagged `samples.Slow`
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then the consolidated output should show the test `writes the ledger`
      But the consolidated output should not show the test `reads the ledger`

    Scenario: AC-003 Class globs set by a `ConsolidatedTest` module select the test classes that run
      Given `integrationTests` sets the class glob `samples.LedgerWrite*`
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then the consolidated output should show the suite `samples.LedgerWriteIt`
      But the consolidated output should not show the suite `samples.LedgerReadIt`

  Rule: A `ConsolidatedTest` module's output arguments choose the outputs of `scalatest/test`

    Background:
      Given the build has the test module `core.it`
      And the `ConsolidatedTest` module `integrationTests` sets the module selector `core.it`

    Scenario: AC-004 An output argument set by a `ConsolidatedTest` module writes the output it names
      Given `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then `reports/integration.json` should hold the JSON output of the tests of `core.it`

    Scenario Outline: AC-007 An output argument without a path, set by a `ConsolidatedTest` module, writes its output in that `ConsolidatedTest` module's own folder
      Given `integrationTests` sets an output argument that writes <output> without naming its file
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then `out/integrationTests/<file>` should hold the <output> of the tests of `core.it`

      Examples: Outputs that each have their own file name
        | output                | file              |
        | JSON output           | consolidated.json |
        | human-readable output | consolidated.txt  |

  Rule: A `ConsolidatedTest` module can override an argument of the argument value it starts from

    Background:
      Given the build has the test module `core.it`
      And the argument value `shared` sets the module selector `core.it`
      And `shared` sets an output argument that shows human-readable output

    Scenario: AC-010 A later `-o` output argument replaces the one the `ConsolidatedTest` module starts from
      Given the `ConsolidatedTest` module `integrationTests` starts from `shared`
      And `integrationTests` sets an output argument that shows no consolidated output
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then the consolidated output should not be shown

    Scenario: AC-011 A `ConsolidatedTest` module leaves the argument value it starts from unchanged
      Given the `ConsolidatedTest` module `integrationTests` starts from `shared`
      And `integrationTests` sets an output argument that shows no consolidated output
      And the `ConsolidatedTest` module `smokeTests` starts from `shared`
      When Priya runs the `ConsolidatedTest` module `smokeTests`
      Then the consolidated output should show the module `core.it`

  Rule: `scalatest/test` run by a `ConsolidatedTest` module keeps its module folders in that module's own folder

    Scenario: AC-012 `scalatest/test` run by a `ConsolidatedTest` module keeps a selected test module's folder under the `ConsolidatedTest` module's own folder
      Given the build has the test module `core.it`
      And the `ConsolidatedTest` module `integrationTests` sets the module selector `core.it`
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then the module folder of `core.it` should be `out/integrationTests/modules/core.it`

  Rule: A `ConsolidatedTest` module that the plugin does not take is refused

    Scenario Outline: AC-008 A build defining a `ConsolidatedTest` module that the plugin does not take fails to compile
      Given the build defines <module>
      When Priya compiles the build
      Then the build should fail to compile

      Examples: `ConsolidatedTest` modules that the plugin's types refuse
        | module                                                                                                                   |
        | a `ConsolidatedTest` module with an output argument that shows JSON output                                               |
        | a `ConsolidatedTest` module with an output argument that writes JSON output without colour to `reports/integration.json` |
        | a `ConsolidatedTest` module that selects the module `core`, which is not a test module, by its reference in the build    |
        | a test module that also extends `ConsolidatedTest`                                                                       |
        | a `ConsolidatedTest` module with a command named `consolidated` that takes no parameters                                 |

    Scenario: AC-009 A `ConsolidatedTest` module that sets a thread count below 1 fails before any test runs
      Given the `ConsolidatedTest` module `integrationTests` sets a thread count of 0
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then `integrationTests` should fail
      But no tests should run

  Rule: Mill's test tasks do not run `scalatest/test` through a `ConsolidatedTest` module

    Scenario: AC-005 Mill's test tasks, run across the build, leave a `ConsolidatedTest` module's output unwritten
      Given the build has the test module `core.it`
      And the `ConsolidatedTest` module `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs `mill __.testForked`
      Then Mill should run the tests of `core.it`
      But `reports/integration.json` should not exist
```

### Epic coverage

| Epic requirement | Covered by                                                                                     |
|------------------|------------------------------------------------------------------------------------------------|
| R-126            | AC-001, AC-002, AC-003, AC-004, AC-006, AC-007, AC-008, AC-009, AC-010, AC-011, AC-012         |
| R-055            | AC-001, AC-002, AC-003                                                                         |
| R-092            | AC-001                                                                                         |
