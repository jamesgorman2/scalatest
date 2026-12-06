# Failed nodes

Scale: feature.

## Summary

Before this feature, neither the human-readable output nor the JSON output shows which nodes failed. Which nodes failed is not used to decide whether the test command fails. Some suites, scopes and tests that ran and have no closing event have no outcome. Examples are a test that sent only a message in a run that completed, and a test that was opened in a run that does not finish. The human-readable output shows a test that ran and has neither a closing event nor an outcome as succeeded. In a run that completed, a suite, scope or test that ran and has neither a closing event nor an outcome does not fail the test command.

## Plan

[Plan: Failed nodes](https://github.com/jamesgorman2/scalatest/issues/391)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this document.
- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- The consolidation decides, for each node, whether the node failed.
- The consolidation state, and the modules that failed the test command, follow the Rule **The test command fails where any node has failed**. The test command's failure names those modules. The test command's failure names the root only where a failure is attached to the root.
- `mill-plugin/README.md` § Running the test command states that a failed node fails the test command, in place of that section's items for a failed or canceled test, an aborted suite, an aborted or stopped run and a test worker that dies.
- **Read the root** (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library) gives whether the root and each module failed.
- **Add a run** (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library) gains a value saying whether the run's test worker wrote its result for Mill. The test command gives that value once the test worker has ended.
- **Add a process that ended before any run existed in it** (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library) follows the Rule **The module of a process that ends before any run exists in it has a failure attached**.
- The consolidation aborts suites, scopes, tests and runs as the Features **Nodes that ran without a closing event** and **Runs aborted with reason process failed** state.
- The JSON output records whether a node failed as the boolean key `failed`, on each node that the Feature **Failed nodes in the JSON output** names. `mill-plugin/consolidated.schema.json` and `mill-plugin/JSON.md` gain the key.
- `mill-plugin/JSON.md` § Test node, `outcome`, states the outcomes that this feature writes on suites, scopes and tests, and states what `mill-plugin/consolidated.schema.json` accepts.
- `mill-plugin/consolidated.schema.json` `$defs/testNode`, `outcome`, accepts `aborted` on every suite, scope or test that ran and has no closing event, whether or not the node was opened.
- `mill-plugin/JSON.md` § Run node gains a `reason` entry. The `outcome` and `reason` entries of `mill-plugin/JSON.md` § Run node, and `mill-plugin/consolidated.schema.json` `$defs/run`, `reason`, state the outcomes and reasons that this feature writes on runs.
- The human-readable output follows the Rule **A failed node's own lines are red where the human-readable output prints in colour**, and `mill-plugin/README.md` § Running the test command states the rule beside the `w` formatting character.
- The human-readable output follows the Rule **A scope that has failed is kept where filtering characters omit all its children**, and `mill-plugin/README.md` § Running the test command states the rule in place of that section's item that omits a scope, whatever the scope's outcome, where all the scope's child scopes and tests are omitted.
- `mill-plugin/README.md` § Running the test command states, in place of the condition "a run of the module did not complete", that the failure for class globs that reached no test result is left out where the Feature **Failure for class globs that reached no test result** leaves it out.

### Out of scope

- Filtering characters on JSON output, including the omission of a scope whose children are all omitted (`../ROADMAP.md` § 18. Filtering characters on JSON output).
- `--halt-on-failure` (`../ROADMAP.md` § 7. `--halt-on-failure`).
- A run that loses one of its processes, other than a run whose test worker ends without writing its result after the run reported that it completed (`../ROADMAP.md` § 8. JVM runs that do not complete).
- The reason, if any, that a suite, scope or test carries where it is aborted for having no closing event in a run that does not finish (`../ROADMAP.md` § 8. JVM runs that do not complete).
- A count of aborted tests in the summary line (`../ROADMAP.md` § 9. Progress output on Mill's console).

## Acceptance criteria

```gherkin
Feature: Failed nodes
  Each node of the consolidated output is the root, a module, a run, a suite, a scope or a test.
  A node fails only where it has a failing outcome, has a failure attached, or has a failed child.
  Whether a node failed is a yes-or-no fact about the node, separate from its outcome: a suite that completed has no outcome and can still have failed.

  Rule: A node with a failing outcome fails
    A failing outcome is any outcome other than succeeded, ignored or pending.

    Scenario: AC-001 A canceled test has failed
      Given test `pops` of suite `StackSpec` ended canceled
      When the consolidation ends
      Then test `pops` should have failed

    Scenario: AC-026 A pending test has not failed
      Given test `pops` of suite `StackSpec` ended pending
      When the consolidation ends
      Then test `pops` should not have failed

  Rule: A node to which a failure is attached fails
    Failures are attached only to the root and to modules.
    A module's compilation error is a failure attached to the module.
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

  Rule: The module of a process that ends before any run exists in it has a failure attached

    Scenario: AC-003 A module whose process ends before any run exists in it has a failure attached
      When a process of `core.test` ends before any run exists in it
      Then `core.test` should have a failure attached saying that a process ended before any run existed in it

  Rule: A node with a failed child fails

    Scenario: AC-004 A failed test fails every node above it
      Given test `pops` in scope `A Stack` of suite `StackSpec`, in run 1 of `core.test`, has failed
      And suite `StackSpec` completed
      When the consolidation ends
      Then each of these nodes should have failed:
        | node              |
        | scope `A Stack`   |
        | suite `StackSpec` |
        | run 1             |
        | `core.test`       |
        | the root          |

  Rule: A node takes no outcome from a failed child

    Scenario: AC-028 A completed suite whose test has failed has no outcome
      Given test `pops` of suite `StackSpec` has failed
      And suite `StackSpec` completed
      When the consolidation ends
      Then suite `StackSpec` should have no outcome

  Rule: The test command fails where any node has failed
    The modules that failed the test command are the modules that have failed.

    Scenario: AC-005 Only the module that has failed fails the test command
      Given Priya's test command ran the tests of `core.test` and `lib.test`
      And `core.test` has failed
      And `lib.test` has not failed
      When the consolidation ends
      Then the modules that failed the test command should be only `core.test`

    Scenario: AC-022 The test command does not fail where no node has failed
      Given Priya's test command ran the tests of `core.test` alone
      And no node has failed
      When the consolidation ends
      Then Priya's test command should not fail
```

```gherkin
Feature: Nodes that ran without a closing event
  A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it. A suite, scope or test is opened where an event that ScalaTest sends reports that the node started. A node's closing event is the event that reports how that node ended.
  A suite, scope or test that ran and has no closing event, other than a pseudo-suite, is aborted once its run's event stream has ended, whether or not the node was opened.
  Whether a run completed, aborted, stopped or does not finish does not change which of its suites, scopes and tests are aborted for having no closing event.

  Scenario: AC-006 A test that ran by sending only a message is aborted in a run that completed
    Given test `pops` of suite `StackSpec` sent the info `pushing 3`
    And test `pops` sent no other event
    And the run reported that it completed
    When the run's event stream ends
    Then test `pops` should be aborted

  Scenario: AC-008 An opened test is aborted in a run that does not finish
    Given test `pops` of suite `StackSpec` was opened
    And test `pops` has no closing event
    And the run does not finish
    When the run's event stream ends
    Then test `pops` should be aborted

  Scenario: AC-019 A pseudo-suite with no closing event is not aborted
    Given the pseudo-suite `DistributedTestRunnerSuite` ran test `pops` of suite `StackSpec`
    And suite `DistributedTestRunnerSuite` has no closing event
    When the run's event stream ends
    Then suite `DistributedTestRunnerSuite` should not be aborted
```

```gherkin
Feature: Runs aborted with reason process failed
  The consolidation aborts a run with reason process failed where a process of the run failed before the run's events or its test worker's result were all written, in the cases that the Rules below state.
  A suite, scope or test ran where an event that ScalaTest sends reports it or a node below it. A node's closing event is the event that reports how that node ended.
  A suite, scope or test is opened where an event that ScalaTest sends reports that the node started. A suite whose `run` is called directly, such as a suite that a test runs or a suite nested in a `DocSpec`, is never opened.

  Rule: A run that does not finish is aborted with reason process failed

    Scenario: AC-015 A run that does not finish is aborted with reason process failed
      Given the run of `core.test` does not finish
      When the run's event stream ends
      Then the run should be aborted with reason process failed

  Rule: A run that reported that it completed is aborted with reason process failed where its test worker then ends without writing its result

    Scenario: AC-027 A run that reported that it completed is aborted with reason process failed where its test worker ends without writing its result
      Given the run of `core.test` reported that it completed
      And every suite, scope and test that ran in the run has a closing event
      When the run's test worker ends without writing its result
      Then the run should be aborted with reason process failed

  Rule: A run that reported that it completed is aborted with reason process failed where a suite, scope or test that ran in it has no closing event
    A suite, scope or test that has no closing event does not abort the run where it is:
    - a pseudo-suite;
    - a suite that was never opened; or
    - below a suite whose closing event reports that the suite aborted.
    A run that reported that it aborted or stopped keeps that outcome, whether or not a suite, scope or test that ran in it has no closing event.

    Background:
      Given test `pops` of suite `StackSpec` was opened in the run of `core.test`
      And test `pops` has no closing event

    Scenario: AC-009 A run that reported that it completed while an opened test has no closing event is aborted with reason process failed
      Given the run reported that it completed
      And suite `StackSpec` completed
      When the run's event stream ends
      Then the run should be aborted with reason process failed

    Scenario: AC-025 A run that reported that it completed is not aborted where an opened test that has no closing event is below a suite that aborted
      Given the run reported that it completed
      And suite `StackSpec` aborted
      When the run's event stream ends
      Then the run should not be aborted

    Scenario: AC-024 A run that reported that it stopped while an opened test has no closing event stays stopped
      Given the run reported that it stopped
      When the run's event stream ends
      Then the run should be stopped
```

```gherkin
Feature: Failure for class globs that reached no test result
  Where class globs are given, the failure for class globs that reached no test result is attached to a module once every test worker of the module has ended and no run of the module has reported a test result.
  The failure for class globs that reached no test result is left out where:
  - laying out the files of a fork group of the module, or starting or running a test worker of the module, failed; or
  - a test worker of the module ended without writing its result and, once every test worker of the module has ended, either:
    - another failure is attached to the module; or
    - a run of the module is aborted or stopped.

  Background:
    Given Priya's test command was given the class glob `samples.StackSpec`
    And no run of `core.test` reported a test result

  Scenario: AC-016 Class globs that reached no test result add no failure where a run of the module is aborted
    Given a run of `core.test` is aborted
    When the last test worker of `core.test` ends without writing its result
    Then the failure for class globs that reached no test result should not be attached to `core.test`

  Scenario: AC-021 Class globs that reached no test result add a failure where every test worker of the module wrote its result
    Given every other test worker of `core.test` ended having written its result
    When the last test worker of `core.test` ends having written its result
    Then the failure for class globs that reached no test result should be attached to `core.test`
```

```gherkin
Feature: Failed nodes in the human-readable output
  The human-readable output marks a failed node by the colour of its own lines, and keeps a failed scope whose child scopes and tests are all omitted.
  The human-readable output prints in colour unless the formatting character `w` is given.

  Rule: A failed node's own lines are red where the human-readable output prints in colour
    A node's own lines are the node's line, the lines of its closing event's throwable, and the lines that show the node's outcome, its outcome message and any failure attached to it.
    A node's line is:
    - `Consolidated tests:` for the root;
    - `[core.test]` for a module;
    - `Run 1:` for a run; and
    - the line that shows a suite's, scope's or test's label or name, for that suite, scope or test.
    Failing does not make the human-readable output show the root's line or a run's line where the output would not otherwise show that line.
    A failed node's messages, such as an info, and the test output captured against it, are printed as they are for a node that has not failed.
    With the formatting character `w`, a failed node's lines are printed as they are for a node that has not failed.

    Scenario: AC-011 The line of a failed suite is red
      Given suite `StackSpec` has failed
      And test `pushes` of suite `StackSpec` has not failed
      When the consolidation writes the human-readable output in colour
      Then the line of suite `StackSpec` should be red
      But the line of test `pushes` should not be red

    Scenario: AC-017 The info of a failed suite keeps its colour
      Given suite `StackSpec` has failed
      And suite `StackSpec` sent the info `loading fixtures`
      When the consolidation writes the human-readable output in colour
      Then the info `loading fixtures` should be printed as it is for a suite that has not failed

    Scenario: AC-018 The line of a failed suite has no mark without colour
      Given suite `StackSpec` has failed
      When the consolidation writes the human-readable output with the formatting character `w`
      Then the line of suite `StackSpec` should be printed as it is for a suite that has not failed

  Rule: A scope that has failed is kept where filtering characters omit all its children
    A scope that has at least one child scope or test, and whose child scopes and tests are all omitted, is omitted where, and only where, the scope has not failed.

    Scenario: AC-012 A scope that has failed is kept where succeeded tests are omitted
      Given scope `A Stack` of suite `StackSpec` has failed
      And every test in scope `A Stack` succeeded
      When the consolidation writes the human-readable output with the filtering character `c`
      Then the output should show scope `A Stack`

    Scenario: AC-023 A scope that has not failed is omitted where succeeded tests are omitted
      Given scope `A Stack` of suite `StackSpec` has not failed
      And every test in scope `A Stack` succeeded
      When the consolidation writes the human-readable output with the filtering character `c`
      Then the output should not show scope `A Stack`
```

```gherkin
Feature: Failed nodes in the JSON output
  The JSON output shows whether each node failed: the root, each module, each run, and each suite, scope and test.

  Scenario: AC-013 The JSON output shows a failed suite as failed where its test has not failed
    Given suite `StackSpec` has failed
    And test `pushes` of suite `StackSpec` has not failed
    When the consolidation writes the JSON output
    Then the JSON output should show suite `StackSpec` as failed
    And the JSON output should show test `pushes` as not failed
```

### Epic coverage

| Epic requirement | Covered by                                             |
|------------------|--------------------------------------------------------|
| R-046c           | AC-001, AC-026, AC-002, AC-014, AC-003, AC-004, AC-028 |
| R-137            | AC-005, AC-022                                         |
| R-095b           | AC-006, AC-008, AC-019                                 |
| R-102            | AC-015, AC-027, AC-009, AC-025, AC-024                 |
| R-148            | AC-013                                                 |
| R-149            | AC-011, AC-017, AC-018                                 |
| R-127b           | AC-012, AC-023                                         |
