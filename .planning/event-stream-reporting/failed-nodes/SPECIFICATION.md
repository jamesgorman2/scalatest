# Failed nodes

Scale: feature.

## Summary

Before this feature, whether the test command fails rests on its own list of conditions, not on which nodes failed. Neither the human-readable nor the JSON output shows which nodes failed. A suite, scope or test that ran and has no closing event has no outcome, and the human-readable output shows it as succeeded, in two cases:

- its run does not finish;
- its run completed and the node's start was never reported, as for a test that sent only a message.

In a run that completed, such a node does not fail the test command.

## Plan

[Plan: Failed nodes](https://github.com/jamesgorman2/scalatest/issues/391)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this document.
- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- The consolidation decides, for each node, whether the node failed.
- Whether the consolidation state is failed, and which modules the test command's failure names, rest only on which nodes failed.
- `mill-plugin/README.md` § Running the test command states that a failed node fails the test command. This statement replaces that section's items for a failed or canceled test, an aborted suite, an aborted or stopped run and a test worker that dies.
- **Read the root** (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library) gives whether the root and each module failed.
- **Add a process that ended before any run existed in it** (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library) attaches an error to the process's module.
- The consolidation gives an outcome to each suite, scope or test that ran and has no closing event, and to the run it ran in, as the Features **Nodes that ran without a closing event** and **Runs aborted with reason process failed** state.
- The JSON output records whether each node failed as the key `failed`, a boolean present on the root, every module, every run node and every test node. `mill-plugin/consolidated.schema.json` and `mill-plugin/JSON.md` gain the key.
- `mill-plugin/JSON.md` § Test node, `outcome`, and `mill-plugin/consolidated.schema.json` `$defs/testNode`, `outcome`, state the outcomes that this feature writes on suites, scopes and tests. Both accept `aborted` on every suite, scope or test that ran and has no closing event, whether or not the node's start was reported.
- `mill-plugin/JSON.md` § Run node, `outcome` and `reason`, and `mill-plugin/consolidated.schema.json` `$defs/run`, `reason`, state the outcomes and reasons that this feature writes on runs.
- The human-readable output prints a failed node's own lines in red where it prints in colour. `mill-plugin/README.md` § Running the test command states this beside the `w` formatting character.
- The human-readable output keeps a scope that has failed where filtering characters omit all its children. `mill-plugin/README.md` § Running the test command states this beside its other filtering rules.
- `mill-plugin/README.md` § Running the test command states that the error for class globs that reached no test result is left out where a test worker ended without its result and a run of the module is aborted or stopped. This condition replaces "a run of the module did not complete".

### Out of scope

- Filtering characters on JSON output, including the omission of a scope whose children are all omitted (`../ROADMAP.md` § 18. Filtering characters on JSON output).
- `--halt-on-failure` (`../ROADMAP.md` § 7. `--halt-on-failure`).
- A run that loses one of its processes (`../ROADMAP.md` § 8. JVM runs that do not complete).
- The reason, if any, that a suite, scope or test carries where it is aborted for having no closing event in a run that does not finish (`../ROADMAP.md` § 8. JVM runs that do not complete).
- A count of aborted tests in the summary line (`../ROADMAP.md` § 9. Progress output on Mill's console).

## Acceptance criteria

```gherkin
Feature: Failed nodes
  Each node of the consolidated tree is the root, a module, a run, a suite, a scope or a test.
  A node fails only where it has a failing outcome, has an error attached, or has a failed child.
  Whether a node failed is a yes-or-no fact about the node, separate from its outcome: a suite that completed has no outcome and can still have failed.

  Rule: A node with a failing outcome fails
    A failing outcome is any outcome other than succeeded, ignored or pending.

    Scenario Outline: AC-001 A test fails where its outcome is a failing outcome
      Given test `pops` of suite `StackSpec` in `core.test` ended <outcome>
      When the consolidation ends
      Then whether test `pops` failed should be <failed>

      Examples: A failing outcome and an outcome that is not failing
        | outcome  | failed |
        | canceled | yes    |
        | pending  | no     |

  Rule: A node to which an error is attached fails
    Errors, such as a module's compilation error, are attached only to the root and to modules.
    A message that carries an exception is not an error attached to its node.

    Scenario: AC-002 A module to which a compilation error is attached has failed
      Given a compilation error is attached to `core.test`
      When the consolidation ends
      Then `core.test` should have failed

    Scenario: AC-014 A suite whose alert carries an exception has not failed
      Given suite `StackSpec` completed
      And every test of suite `StackSpec` succeeded
      And suite `StackSpec` sent an alert carrying an exception
      When the consolidation ends
      Then suite `StackSpec` should not have failed

  Rule: A process that ends before any run exists in it attaches an error to its module

    Scenario: AC-003 A process of a module that ends before any run exists in it leaves an error on the module
      When a process of `core.test` ends before any run exists in it
      Then `core.test` should have an error attached saying that a process ended before any run existed in it

  Rule: A node with a failed child fails
    A node's outcome does not change when one of its children fails.

    Scenario: AC-004 A failed test fails every node above it
      Given test `pops` in scope `A Stack` of suite `StackSpec`, in run 1 of `core.test`, failed
      And suite `StackSpec` completed
      When the consolidation ends
      Then each of these nodes should have failed:
        | node              |
        | scope `A Stack`   |
        | suite `StackSpec` |
        | run 1             |
        | `core.test`       |
        | the root          |
      But suite `StackSpec` should have no outcome

  Rule: The test command fails where any node has failed
    The test command's failure names each module that has failed.

    Scenario: AC-005 An aborted test fails the test command for its module alone
      Given Priya's test command ran the tests of `core.test` and `lib.test`
      And test `pops` in `core.test` is aborted
      And every other test succeeded
      When the consolidation ends
      Then the modules that failed the test command should be only `core.test`

    Scenario: AC-022 The test command does not fail where no node has failed
      Given no node has failed
      When the consolidation ends
      Then the consolidation state should not be failed
```

```gherkin
Feature: Nodes that ran without a closing event
  A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it.
  A node's closing event is the event that reports how that node ended.
  A pseudo-suite is a suite that ScalaTest creates only to run another suite's tests, such as `DistributedTestRunnerSuite`, the instance that `ConfigMapWrapperSuite` wraps, or the per-test instance that `OneInstancePerTest`, `RandomTestOrder` or `ParallelTestExecution` creates.

  Rule: A suite, scope or test that ran and has no closing event, other than a pseudo-suite, is aborted once its run's event stream has ended
    This holds in every run: a run that completed, aborted or stopped, and a run that does not finish.
    A run does not finish where its event stream ends without recording how the run ended, as when its process dies.
    This holds whether or not the node's start was reported.
    A suite that user code runs itself, such as a suite that a test runs, is not a pseudo-suite.

    Scenario: AC-006 A test that ran by sending only a message is aborted in a run that completed
      Given test `pops` of suite `StackSpec` sent the info `pushing 3`
      And test `pops` sent no other event
      And the run reported that it completed
      When the run's event stream ends
      Then test `pops` should be aborted

    Scenario: AC-007 A suite that a test ran is aborted where it has no closing event
      Given test `runs the helper` of suite `OuterSpec` ran suite `HelperSpec`
      And suite `HelperSpec` has no closing event
      And the run reported that it completed
      When the run's event stream ends
      Then suite `HelperSpec` should be aborted

    Scenario: AC-008 A started test is aborted in a run that does not finish
      Given test `pops` of suite `StackSpec` started
      And test `pops` has no closing event
      And the run's event stream does not record how the run ended
      When the run's event stream ends
      Then test `pops` should be aborted

    Scenario: AC-019 A pseudo-suite with no closing event is not aborted
      Given suite `StackSpec` mixes in `OneInstancePerTest`
      And each test of suite `StackSpec` ran in a per-test instance that has no closing event
      And suite `StackSpec` completed
      When the run's event stream ends
      Then no suite of the run should be aborted
```

```gherkin
Feature: Runs aborted with reason process failed
  A run does not finish where its event stream ends without recording how the run ended, as when its process dies.
  A node's closing event is the event that reports how that node ended.
  A pseudo-suite is a suite that ScalaTest creates only to run another suite's tests, such as `DistributedTestRunnerSuite`, the instance that `ConfigMapWrapperSuite` wraps, or the per-test instance that `OneInstancePerTest`, `RandomTestOrder` or `ParallelTestExecution` creates.

  Rule: A run that does not finish is aborted with reason process failed

    Scenario: AC-015 A run that does not finish is aborted with reason process failed
      Given the event stream of the run of `core.test` does not record how the run ended
      When the run's event stream ends
      Then the run should be aborted with reason process failed

  Rule: A run that reports that it completed while a suite, scope or test that ran in it, other than a pseudo-suite, has no closing event is aborted with reason process failed
    A run that reported that it aborted or stopped keeps that outcome, whether or not a suite, scope or test that ran in it has no closing event.

    Scenario: AC-009 A run that reported that it completed while a started test has no closing event is aborted with reason process failed
      Given the run of `core.test` reported that it completed
      And test `pops` started in that run
      And test `pops` has no closing event
      When the run's event stream ends
      Then the run should be aborted with reason process failed

    Scenario: AC-020 A run that reported that it completed while only a pseudo-suite has no closing event is not aborted
      Given the run of `core.test` reported that it completed
      And suite `StackSpec` of that run mixes in `OneInstancePerTest`
      And each test of suite `StackSpec` ran in a per-test instance that has no closing event
      And suite `StackSpec` completed
      When the run's event stream ends
      Then the run should not be aborted
```

```gherkin
Feature: Error for class globs that reached no test result
  A module can hold the error for class globs that reached no test result once all of these hold:
  class globs are given;
  every test worker of the module has ended;
  no run of the module has reported a test result.
  A test result is a report of a test as succeeded, failed, ignored, pending or canceled, or of a suite as aborted.

  Rule: The error for class globs that reached no test result is left out where a test worker ended without its result while a run of its module is aborted or stopped
    This holds whatever aborted the run, including a run aborted with reason process failed after it reported that it completed.

    Scenario: AC-016 Class globs that reached no test result add no error where a run that reported that it completed was aborted with reason process failed
      Given Priya's test command was given the class glob `samples.StackSpec`
      And no run of `core.test` reported a test result
      And a run of `core.test` was aborted with reason process failed after it reported that it completed
      When the last test worker of `core.test` ends without its result
      Then `core.test` should not hold the error for class globs that reached no test result

    Scenario: AC-021 Class globs that reached no test result add an error where no run of the module is aborted or stopped
      Given Priya's test command was given the class glob `samples.StackSpec`
      And no run of `core.test` reported a test result
      And every run of `core.test` completed
      When the last test worker of `core.test` ends without its result
      Then `core.test` should hold the error for class globs that reached no test result
```

```gherkin
Feature: Failed nodes in the human-readable output
  The human-readable output prints in colour unless the formatting character `w` is given.

  Rule: A failed node's own lines are red where the human-readable output prints in colour
    A node's own lines are the lines that show its label or name, its outcome, its outcome message and any error attached to it.
    The output attached to a failed node is printed as it is for a node that has not failed.
    With the formatting character `w`, a failed node's lines are printed as they are for a node that has not failed.

    Scenario: AC-011 The line of a failed suite is red
      Given suite `StackSpec` has failed
      And test `pushes` of suite `StackSpec` has not failed
      When Priya's human-readable output is written in colour
      Then the line of suite `StackSpec` should be red
      But the line of test `pushes` should not be red

    Scenario: AC-017 The info of a failed suite keeps its colour
      Given suite `StackSpec` has failed
      And suite `StackSpec` sent the info `loading fixtures`
      When Priya's human-readable output is written in colour
      Then the info `loading fixtures` should be green

    Scenario: AC-018 The line of a failed suite has no mark without colour
      Given suite `StackSpec` has failed
      When Priya's human-readable output is written with the formatting character `w`
      Then the line of suite `StackSpec` should read `StackSpec:`

  Rule: A scope that has failed is kept where filtering characters omit all its children
    A scope whose children are all omitted is omitted where, and only where, the scope has not failed.
    An omitted scope counts as an omitted child of its parent scope.

    Scenario: AC-012 An aborted scope whose tests all succeeded is kept where succeeded tests are omitted
      Given scope `A Stack` of suite `StackSpec` is aborted
      And every test in scope `A Stack` succeeded
      When Priya's human-readable output is written with the filtering character `c`
      Then the output should show scope `A Stack`

    Scenario: AC-023 A scope that has not failed is omitted where succeeded tests are omitted
      Given scope `A Stack` of suite `StackSpec` has not failed
      And every test in scope `A Stack` succeeded
      When Priya's human-readable output is written with the filtering character `c`
      Then the output should not show scope `A Stack`
```

```gherkin
Feature: Failed nodes in the JSON output
  The JSON output shows, for each node, whether the node failed: the root, each module, each run, and each suite, scope and test.

  Scenario: AC-013 The JSON output shows which nodes failed
    Given suite `StackSpec` has failed
    And test `pushes` of suite `StackSpec` has not failed
    When the JSON output is written
    Then the JSON output should show suite `StackSpec` as failed
    And the JSON output should show test `pushes` as not failed
```

### Epic coverage

| Epic requirement | Covered by                     |
|------------------|--------------------------------|
| R-046c           | AC-001, AC-002, AC-014, AC-004 |
| R-095b           | AC-006, AC-007, AC-008, AC-019 |
| R-102            | AC-015, AC-009, AC-020         |
| R-148            | AC-013                         |
| R-149            | AC-011, AC-017, AC-018         |
| R-127b           | AC-012, AC-023                 |
