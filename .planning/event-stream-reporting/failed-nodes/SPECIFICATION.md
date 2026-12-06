# Failed nodes

Scale: feature.

## Summary

The consolidation decides whether the test command fails from a list of its own triggers, not from one rule about which nodes failed, and neither the human-readable nor the JSON output shows which nodes failed. A suite, scope or test that ran without a closing event, such as a test that sent only a message, gets no outcome in a run that completed or in a run that does not finish. Such a node shows as succeeded, and in a run that completed it passes the test command ([A test with no recorded outcome in a completed run passes the test command](https://github.com/jamesgorman2/scalatest/issues/357)).

## Plan

[Plan: Failed nodes](https://github.com/jamesgorman2/scalatest/issues/391)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this document.
- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- The consolidation decides, for each node, whether the node failed. A node is the root, a module, a run, a suite, a scope or a test.
- Whether the consolidation state is failed, and which modules the test command's failure names, rest only on which nodes failed. `mill-plugin/README.md` § Running the test command states that a failed node fails the test command, in place of its items for a failed or canceled test, an aborted suite, an aborted or stopped run and a test worker that dies.
- **Read the root** (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library) gives whether the root and each module failed.
- **Add a process that ended before any run existed in it** attaches a failure to the process's module.
- Every suite, scope or test that ran and has no closing event is aborted once its run's event stream has ended, in every run, including a run that does not finish.
- A run that does not finish is aborted with reason *process failed*. A run that reports that it completed while a suite, scope or test that ran in it has no closing event is also aborted with reason *process failed*.
- The JSON output records whether each node failed as the key `failed`, a boolean present on the root, every module, every run node and every test node. `mill-plugin/consolidated.schema.json` and `mill-plugin/JSON.md` gain the key.
- `mill-plugin/JSON.md` § Test node, `outcome`, and § Run node, `outcome` and `reason`, and `mill-plugin/consolidated.schema.json` `$defs/run`, `reason`, state the outcomes and reasons that this feature writes.
- The human-readable output prints a failed node's own lines in red where it prints in colour. `mill-plugin/README.md` § Running the test command states this beside the `w` formatting character.
- The human-readable output keeps a scope that has failed where filtering characters omit all its children. `mill-plugin/README.md` § Running the test command states this beside its other filtering rules.
- `mill-plugin/README.md` § Running the test command leaves out the failure for class globs that reached no test result where a test worker ended without its result and a run of the module is aborted or stopped, in place of "a run of the module did not complete".

### Out of scope

- Filtering characters on JSON output, including the omission of a scope whose children are all omitted (`../ROADMAP.md` § 18. Filtering characters on JSON output).
- `--halt-on-failure` (`../ROADMAP.md` § 7. `--halt-on-failure`).
- A run that loses one of its processes, and the reason, if any, that a suite, scope or test aborted for having no closing event carries in a run that does not finish (`../ROADMAP.md` § 8. JVM runs that do not complete).
- A count of aborted tests in the summary line (`../ROADMAP.md` § 9. Progress output on Mill's console).

## Acceptance criteria

```gherkin
Feature: Failed nodes
  Each node of the consolidated tree is the root, a module, a run, a suite, a scope or a test.
  Whether a node failed is a yes-or-no fact about the node, separate from its outcome: a suite that completed has no outcome and can still have failed.

  Rule: A node with a failing outcome fails
    A failing outcome is any outcome other than succeeded, ignored or pending.
    The failing outcomes are failed, canceled, aborted, including aborted with reason not run, and stopped.

    Scenario Outline: AC-001 A test fails only where its outcome is a failing outcome
      Given test `pops` of suite `StackSpec` in `core.test` ended <outcome>
      When the consolidation ends
      Then whether test `pops` failed should be <failed>

      Examples: A failing outcome and an outcome that is not failing
        | outcome  | failed |
        | canceled | yes    |
        | pending  | no     |

  Rule: A node to which a failure is attached fails
    Only the root and modules have failures attached, such as a module's compilation error.
    A message that carries an exception is not a failure attached to its node.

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

  Rule: A process that ends before any run exists in it attaches a failure to its module

    Scenario: AC-003 A process of a module that ends before any run exists in it leaves a failure on the module
      Given Priya's test command is running the tests of `core.test`
      When a process of `core.test` ends before any run exists in it
      Then `core.test` should have a failure attached saying that a process ended before any run existed in it

  Rule: A node with a failed child fails
    Failure passes up the tree from each node to its parent, up to the root.
    A node's outcome does not change when one of its children fails.

    Scenario: AC-004 A failed test fails every node above it
      Given test `pops` in scope `A Stack` of suite `StackSpec`, in run 1 of `core.test`, failed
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
      Then the test command's failure should name only `core.test`
```

```gherkin
Feature: Nodes that ran without a closing event
  A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it.
  A node's closing event is the event that reports how that node ended.
  A run does not finish where its event stream ends without recording how the run ended, as when its process dies.

  Rule: A suite, scope or test that ran and has no closing event is aborted once its run's event stream has ended
    This holds in every run: a run that completed, aborted or stopped, and a run that does not finish.
    It holds whether or not the node's start was reported.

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
```

```gherkin
Feature: Runs aborted with reason process failed
  A run does not finish where its event stream ends without recording how the run ended, as when its process dies.
  A node's closing event is the event that reports how that node ended.

  Rule: A run is aborted with reason process failed where it does not finish, or where it reports that it completed while a suite, scope or test that ran in it has no closing event

    Scenario: AC-015 A run that does not finish is aborted with reason process failed
      Given test `pops` of suite `StackSpec` started in the run of `core.test`
      And the run's event stream does not record how the run ended
      When the run's event stream ends
      Then the run should be aborted with reason process failed

    Scenario: AC-009 A completed run in which a started test has no closing event is aborted with reason process failed
      Given the run of `core.test` reported that it completed
      And test `pops` started in that run
      And test `pops` has no closing event
      When the run's event stream ends
      Then the run should be aborted with reason process failed

  Rule: The failure for class globs that reached no test result is left out where a test worker ended without its result while a run of its module is aborted
    A test result is a report of a test as succeeded, failed, ignored, pending or canceled, or of a suite as aborted.
    This holds whatever aborted the run, including a run aborted with reason process failed after it reported that it completed.

    Scenario: AC-016 Class globs that reached no test result add no failure where a completed run was aborted with reason process failed
      Given Priya's test command was given the class glob `samples.StackSpec`
      And no run of `core.test` reported a test result
      And a run of `core.test` was aborted with reason process failed after it reported that it completed
      When the last test worker of `core.test` ends without its result
      Then `core.test` should not hold the failure that no test matched the class globs
```

```gherkin
Feature: Failed nodes in the human-readable output
  The human-readable output prints in colour unless the formatting character `w` is given.

  Rule: A failed node's own lines are red where the human-readable output prints in colour
    A node's own lines are the lines that show its label or name, its outcome and its failure.
    A failed node's messages and captured output are printed as they are for a node that has not failed.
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
    A scope whose children are all omitted, by filtering characters or by this rule, is omitted only where the scope has not failed.

    Scenario: AC-012 An aborted scope whose tests all succeeded is kept where succeeded tests are omitted
      Given scope `A Stack` of suite `StackSpec` is aborted
      And every test in scope `A Stack` succeeded
      When Priya's human-readable output is written with the filtering character `c`
      Then the output should show scope `A Stack`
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

| Epic requirement | Covered by                                     |
|------------------|------------------------------------------------|
| R-046c           | AC-001, AC-002, AC-014, AC-003, AC-004, AC-005 |
| R-095b           | AC-006, AC-007, AC-008                         |
| R-102            | AC-015, AC-009                                 |
| R-148            | AC-013                                         |
| R-149            | AC-011, AC-017, AC-018                         |
| R-127b           | AC-012                                         |
