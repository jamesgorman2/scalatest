# A module that sets a test command's arguments

Scale: feature.

## Summary

A build's kinds of test run, such as its integration tests or its performance tests, are each a set of test modules and tags. Without this feature, the user gives the test command those module selectors and framework arguments on every `mill` command, so the user, not the build, has to know what makes up each kind of test run. This feature lets a build define a module that sets a test command's arguments, so that a `mill` command naming only that module, such as `mill integrationTests`, runs that test command.

## Plan

[Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. § Epic coverage cites its requirements.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — why a build gives a test command module its arguments as one typed value.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how a test command module's default task runs the test command.

## Scope

- A *test command module* is a module that a build defines to set a test command's arguments. A `mill` command naming only a test command module runs the test command. The arguments the module sets are the test command's whole argument list.
- A build gives a test command module its arguments as one typed value, with one field for each kind of argument that the test command takes (`mill-plugin/README.md` § Running the test command):
  - module selectors;
  - output arguments: the `-o` and each `-f`;
  - class globs;
  - framework arguments.
- `mill-plugin/README.md` states how a build defines a test command module and how a user runs one.

### Out of scope

- Arguments given on the `mill` command that names a test command module, added to the arguments the module sets.
- Setting `--halt-on-failure`. The test command does not take `--halt-on-failure` yet.

## Acceptance criteria

```gherkin
Feature: Test command arguments set by a module

  Rule: A mill command naming only a test command module runs the test command

    Scenario: AC-001 A mill command naming only a test command module runs the tests of the modules its module selectors select
      Given the build has the test modules `core.test`, `core.it` and `util.it`, none of whose definitions names the plugin
      And the test command module `integrationTests` sets the module selectors `core.it` and `util.it`
      When Priya runs `mill integrationTests`
      Then the consolidated output should show the modules `core.it` and `util.it`
      But the consolidated output should not show the module `core.test`

  Rule: A test command module's class globs and framework arguments select the tests that run

    Background:
      Given the test module `core.it` holds these tests:
        | suite                   | test              | tag            |
        | `samples.LedgerWriteIt` | writes the ledger | `samples.Slow` |
        | `samples.LedgerReadIt`  | reads the ledger  |                |
      And the test command module `integrationTests` sets the module selector `core.it`

    Scenario: AC-002 Framework arguments set by a test command module select the tagged tests
      Given `integrationTests` sets the framework arguments `-n samples.Slow`
      When Priya runs the test command module `integrationTests`
      Then the consolidated output should show the test `writes the ledger`
      But the consolidated output should not show the test `reads the ledger`

    Scenario: AC-003 Class globs set by a test command module select the test classes that run
      Given `integrationTests` sets the class glob `samples.LedgerWrite*`
      When Priya runs the test command module `integrationTests`
      Then the consolidated output should show the suite `samples.LedgerWriteIt`
      But the consolidated output should not show the suite `samples.LedgerReadIt`

  Rule: A test command module's output arguments choose the test command's outputs

    Scenario: AC-004 An output argument set by a test command module writes the output it names
      Given the test command module `integrationTests` sets the module selector `core.it`
      And `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs the test command module `integrationTests`
      Then `reports/integration.json` should hold the JSON output of the tests of `core.it`

  Rule: Mill's test tasks do not run a test command module's test command

    Scenario: AC-005 Mill's test tasks run across the build leave a test command module's output unwritten
      Given the build has the test module `core.it`
      And the test command module `integrationTests` sets the module selector `core.it`
      And `integrationTests` sets an output argument that writes JSON output to `reports/integration.json`
      When Priya runs `mill __.test`
      Then `reports/integration.json` should not exist
```

### Epic coverage

| Epic requirement | Covered by                     |
|------------------|--------------------------------|
| R-126            | AC-001, AC-002, AC-003, AC-004 |
| R-055            | AC-001, AC-002, AC-003         |
| R-092            | AC-001                         |
