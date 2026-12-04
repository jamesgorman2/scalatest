# Root output

Scale: feature.

## Summary

Without this feature, the output that Mill's tasks write while the test command runs the selected test modules' tests reaches Mill's console, apart from what each run's processes write and what a module's test discovery writes. Compiler output, for example, interleaves on the console with Mill's progress lines and is missing from the consolidated output. No output is captured against the root.

## Plan

[Plan: Root output](https://github.com/jamesgorman2/scalatest/issues/369)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — why a task's output is captured against the selected test module whose tests depend on the task.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the test command intercepts its nested tasks' lines on Mill's prompt and its own streams, and routes each line to a node or the console.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- Capturing the output that these write, other than the consolidated output itself:
  - the test command's own task;
  - each task of the evaluation of the selected modules' tests that Mill runs nested inside the test command, such as a selected module's compile and the task that runs the module's tests;
  - each task of the check that the test command makes of each selected JVM test module before the consolidation starts.
- Capturing the output of each such task against the one selected test module whose tests depend on the task, and otherwise against the root.
- Capturing each line as the task wrote it, without Mill's line prefix or any colour codes, and only where Mill's console would have shown it at Mill's log level.
- Withholding captured output from Mill's console, so it appears once, in the consolidated output.
- Withholding from Mill's console, without capturing them, Mill's own lines reporting that a task of a nested evaluation failed.
- Capturing against the root the output that Mill itself writes to standard output or standard error, rather than through its logger, while the consolidation is open, on the test command's own thread or in work that the thread hands to Mill's task pool.
- `mill-plugin/JSON.md` § Root states, in its entry for `output`, which output the test command captures against the root.
- `mill-plugin/README.md` § Running the test command states that the human-readable output shows the root's line, `Consolidated tests:`, where a failure is attached to the root or output is captured against the root.
- `mill-plugin/README.md` § Running the test command states which output the test command captures against the root, and points to § Runs in the human-readable output for the output captured against a module.
- `mill-plugin/JSON.md` § Module, in its entry for `output`, and `mill-plugin/README.md` § Runs in the human-readable output state that a module's own output is all the output captured against the module, such as the output of a compile that the module's tests depend on, not only what Mill's test discovery wrote.

### Out of scope

- Any of Mill's own output that § Scope does not name, such as its prompt.
- The output of other tasks named on the same `mill` command line.

## Acceptance criteria

```gherkin
Feature: Output captured outside a run
  Mill runs the selected test modules' tests in an evaluation nested inside the test command. Before that evaluation, the test command checks each selected JVM test module in another nested evaluation, the check.
  The test command's own output is what is written on the test command's own thread, or in work that the thread hands to Mill's task pool, outside a task of either evaluation.
  The output that a task of either evaluation writes outside any run, and the test command's own output, are captured against the most specific node they can be tied to.

  Background:
    Given the build has the JVM test modules `app.test` and `lib.test`

  Rule: A task's output is captured against the one selected test module whose tests depend on the task
    A selected test module's tests depend on a task where the task is that module's own or is upstream of that module's tests.
    A module's own tasks include the check of that module and each task that runs that module's tests.
    The output that Mill's test runner writes for a module outside any run is output of the task that runs that module's tests.
    Where the tests of two or more selected test modules depend on the task, or the tests of none do, the task's output is captured against the root.

    Scenario: AC-001 Compiler output of a module upstream of one selected test module is captured against that test module
      Given `app.test` depends on the module `app`
      And Priya is running the test command on `app.test` only
      When compiling `app` writes the line `[warn] unused import`
      Then `app.test` should have the line `[warn] unused import` captured against it

    Scenario: AC-002 Output that Mill's test runner writes for a selected test module outside any run is captured against that module
      Given Priya is running the test command on `app.test`
      When Mill's test runner writes the line `starting 2 test workers` for `app.test` outside any run
      Then `app.test` should have the line `starting 2 test workers` captured against it

    Scenario: AC-003 Compiler output of a module that two selected test modules depend on is captured against the root
      Given `app.test` and `lib.test` both depend on the module `core`
      And Priya is running the test command on `app.test` and `lib.test`
      When compiling `core` writes the line `[warn] deprecated API`
      Then the root should have the line `[warn] deprecated API` captured against it

  Rule: Output that the check writes before the consolidation starts is captured once the consolidation starts
    The test command holds the check's output until the consolidation starts, then captures each line against the node that any other output of the same task is captured against.
    Where the test command stops before the consolidation starts, the test command writes the check's output to Mill's console.

    Scenario: AC-005 Output of the check of a selected test module is captured against that module
      Given Priya is running the test command on `app.test`
      When checking `app.test` writes the line `resolving app.test`
      Then `app.test` should have the line `resolving app.test` captured against it

    Scenario: AC-006 Output of the check reaches Mill's console where the test command stops before the consolidation starts
      Given Priya is running the test command on `app.test`
      And checking `app.test` wrote the line `resolving app.test`
      When the test command stops before the consolidation starts
      Then Mill's console should show the line `resolving app.test`

  Rule: The test command's own output is captured against the root
    The test command's own output includes the output of the test command's own task.
    The test command's own output also includes what Mill writes to standard output or standard error rather than through its logger.

    Scenario: AC-014 Output of the test command's own task is captured against the root
      Given the consolidation of Priya's test command on `app.test` is open
      When the test command's own task writes the line `waiting for 2 test workers`
      Then the root should have the line `waiting for 2 test workers` captured against it

  Rule: Output of another task named on the same `mill` command line is not captured
    That output reaches Mill's console, even while the consolidation is open.

    Scenario: AC-015 Output of another task named on the same `mill` command line reaches Mill's console
      Given Priya is compiling `lib` on the same `mill` command line as the test command on `app.test`
      And the consolidation of Priya's test command on `app.test` is open
      When compiling `lib` writes the line `[warn] deprecated API`
      Then Mill's console should show the line `[warn] deprecated API`

  Rule: Output is captured, and withheld from Mill's console, only until the consolidation ends
    The consolidation starts once the test command has checked each selected JVM test module, before any test starts.
    The consolidation ends once every run has ended, before the test command writes the consolidated output.
    Captured output is withheld from Mill's console.
    The test command's own output written before the consolidation starts is not captured, and reaches Mill's console.
    Where a line of the test command's own output is unfinished when the consolidation starts, the part of the line written before the start reaches Mill's console.
    The rest of that line is captured as a line of its own.
    Where a line of the test command's own output is unfinished when the consolidation ends, the part of the line written before the end is captured with no line ending.
    The rest of that line reaches Mill's console.
    Output that any task writes after the consolidation ends is not captured, and reaches Mill's console.

    Scenario: AC-004 A compile warning written while the consolidation is open is withheld from Mill's console
      Given the consolidation of Priya's test command on `app.test` is open
      When compiling `app.test` writes the line `[warn] unused import`
      Then Mill's console should not show the line `[warn] unused import` outside the consolidated output

    Scenario: AC-007 Output written after the consolidation ends reaches Mill's console
      Given the consolidation of Priya's test command on `app.test` has ended
      When the test command's own task writes the line `closing 2 test workers`
      Then Mill's console should show the line `closing 2 test workers`

  Rule: Mill's own lines reporting that a task of a nested evaluation failed are neither shown on Mill's console nor captured
    Mill writes the line `[error] <task> task failed`, such as `[error] app.test.compile task failed`, for each named task that fails in the check or in the evaluation of the tests.

    Scenario: AC-008 Mill's line that a compile failed is withheld from Mill's console
      Given Priya is running the test command on `app.test`
      When compiling `app.test` fails
      Then Mill's console should not show the line `[error] app.test.compile task failed`

    Scenario: AC-009 Mill's line that a compile failed is not captured
      Given Priya is running the test command on `app.test`
      When compiling `app.test` fails
      Then `app.test` should not have the line `[error] app.test.compile task failed` captured against it

  Rule: A captured line is the text that the task wrote
    Mill's console shows each line of a task's output after a prefix that Mill adds, such as `12] `, and Mill may colour the line.
    A task such as a compile may also write colour codes itself.
    A captured line keeps neither Mill's prefix nor any colour codes.
    A task of either evaluation, such as a compile, may write several lines in one write.
    Each `\n` in such a write ends a line of the write.
    Each line of such a write is captured as a line of its own, in the order written.
    Where the last line of such a write has no `\n`, that line is captured with no line ending.
    In the test command's own output, each `\n` ends a line, whichever writes the line spans.
    A captured line keeps the line ending it was written with, `\n` or `\r\n`.
    A line that the task wrote to stdout is captured as stdout output.
    A line that the task wrote to stderr, or logged through Mill's logger at any level, is captured as stderr output.

    Scenario: AC-012 A coloured compile warning is captured as its plain text on stderr
      Given Priya is running the test command on `app.test`
      And Mill prefixes each line that compiling `app.test` writes with `12] `
      When compiling `app.test` logs the warning `[warn] unused import` with `warn` in yellow
      Then `app.test` should have the stderr line `[warn] unused import` captured against it

    Scenario: AC-013 Each line of a compile error written in one write is captured as a line of its own
      Given Priya is running the test command on `app.test`
      When compiling `app.test` logs these lines in one write:
        """
        [error] not found: value bar
        [error] one error found
        """
      Then `app.test` should have the stderr line `[error] not found: value bar` captured against it
      And `app.test` should have the stderr line `[error] one error found` captured against it after the line `[error] not found: value bar`

  Rule: A line is captured only where Mill's console would have shown it
    Mill's log level decides which lines Mill's console would have shown.
    A debug line, for example, is captured only where Mill's debug output is on.

    Scenario: AC-010 A debug line is captured where Mill's debug output is on
      Given Priya is running the test command on `app.test` with Mill's debug output on
      When compiling `app.test` writes the debug line `3 sources invalidated`
      Then `app.test` should have the line `3 sources invalidated` captured against it

    Scenario: AC-011 A debug line is not captured where Mill's debug output is off
      Given Priya is running the test command on `app.test` with Mill's debug output off
      When compiling `app.test` writes the debug line `3 sources invalidated`
      Then `app.test` should not have the line `3 sources invalidated` captured against it
```

### Epic coverage

| Epic requirement | Covered by                                     |
|------------------|------------------------------------------------|
| R-050a           | AC-014, AC-015                                 |
| R-087            | AC-002                                         |
| R-097a           | AC-001, AC-002, AC-003, AC-004, AC-005, AC-014 |
| R-097b           | AC-001, AC-002, AC-003, AC-005, AC-014         |
| R-170            | AC-008, AC-009                                 |
