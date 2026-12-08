# A module that sets a test command's arguments

Scale: feature.

## Summary

A build's groups of tests, such as its integration tests or its performance tests, are each a set of test modules and the tests chosen within them by class and by tag. Without this feature, the user gives the test command the module selectors, class globs and framework arguments of a group of tests on every `mill` command. The user, not the build, therefore has to know what makes up each group.

## Plan

[Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. This specification's § Epic coverage lists the acceptance criteria that address each epic requirement.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — why a build gives a test command shortcut its arguments as one typed value, and why each test command shortcut keeps its own module folders.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how a test command shortcut's default task converts the shortcut's arguments and runs the test command.

## Scope

- A *test command shortcut* is a module that a build defines to set a test command's arguments. A `mill` command naming only a test command shortcut runs the test command with the arguments the shortcut sets.
- The test command treats the arguments a test command shortcut sets as it treats the arguments given to `mill scalatest/test`, including the arguments it refuses (`mill-plugin/README.md` § Running the test command).
- A build gives a test command shortcut its arguments as one typed value, with one field for each of these kinds of argument:
  - module selectors;
  - output arguments;
  - class globs;
  - framework arguments.
- Each field of a test command shortcut's typed value holds typed values, not strings in the test command's syntax. For example, a framework argument that selects the tests tagged `samples.Slow` is a typed value, not the string `-n samples.Slow`.
- The test command that a test command shortcut runs keeps its module folders in the folder `modules` under the shortcut's own folder in Mill's output folder, such as `out/integrationTests/modules/core.it` for the module `core.it` under the shortcut `integrationTests`. The test command that `mill scalatest/test` runs does not move its module folders.
- `mill-plugin/README.md` states:
  - how a build defines a test command shortcut, and how a user runs one;
  - in § The module folder, where the test command keeps its module folders when a test command shortcut runs it and when `mill scalatest/test` runs it, and that a test command shortcut must not have a child module named `modules`;
  - in § Adding the plugin to a build, that a build defining a test command shortcut names the plugin in that shortcut's definition.

### Out of scope

- Arguments given on the `mill` command that names a test command shortcut, added to the arguments the shortcut sets.
- Setting `--halt-on-failure`. The test command does not take `--halt-on-failure` yet.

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

    Scenario: AC-004 An output argument set by a test command shortcut writes the output it names
      Given the build has the test module `core.it`
      And the test command shortcut `integrationTests` sets the module selector `core.it`
      And `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs the test command shortcut `integrationTests`
      Then `reports/integration.json` should hold the JSON output of the tests of `core.it`

  Rule: Mill's test tasks do not run a test command shortcut's test command

    Scenario: AC-005 Mill's test tasks, run across the build, leave a test command shortcut's output unwritten
      Given the build has the test module `core.it`
      And the test command shortcut `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs `mill __.test`
      Then Mill should run the tests of `core.it`
      But `reports/integration.json` should not exist
```

### Epic coverage

| Epic requirement | Covered by                             |
|------------------|----------------------------------------|
| R-126            | AC-001, AC-002, AC-003, AC-004, AC-006 |
| R-055            | AC-001, AC-002, AC-003                 |
| R-092            | AC-001                                 |
