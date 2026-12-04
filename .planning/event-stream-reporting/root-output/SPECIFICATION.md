# Root output

Scale: feature.

## Summary

While the test command runs the selected test modules' tests, the output that Mill's tasks write reaches Mill's console, apart from what each run's processes write and what a module's test discovery writes. Compiler output, for example, interleaves with the progress on the console and is missing from the consolidated output. The test command never captures output against the root.

## Plan

[Plan: Root output](https://github.com/jamesgorman2/scalatest/issues/369)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — why a task's output is captured against the selected test module whose tests depend on the task.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the test command intercepts its nested tasks' lines on Mill's prompt and routes each to a node or the console.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- Capturing the output that these write, other than the consolidated output itself:
  - the test command's own task, while the consolidation is open;
  - each task of Mill's evaluation of the selected modules' tests, which runs nested inside the test command. A selected module's compile and the task that runs the module's tests are examples of such tasks.
  - each task of the check that the test command makes of each selected JVM test module before the consolidation starts. The test command holds this output until the consolidation starts. Where the test command stops before the consolidation starts, it writes this output to Mill's console.
- Capturing that output against the one selected test module whose tests depend on the task, and otherwise against the root. Output that a module's test discovery writes is still captured against that module.
- Capturing each line as the task wrote it, without Mill's line prefix or any colour codes, and only where Mill's console would have shown it at Mill's log level.
- Withholding captured output from Mill's console, so it appears once, in the consolidated output.
- Withholding from Mill's console, without capturing them, Mill's own lines reporting that a task of the nested evaluation failed.
- `mill-plugin/JSON.md` § Root states, in its entry for `output`, which output the test command captures against the root.
- `mill-plugin/README.md` § Running the test command states that the root's line is shown where a failure is attached to the root or output is captured against it, and which output the test command captures against a module and against the root.

### Out of scope

- Mill's own output other than its lines reporting that a task of the nested evaluation failed, such as its prompt.
- The output of other tasks named on the same `mill` command line.

## Acceptance criteria

```gherkin
Feature: Output captured outside a run
  Mill runs the selected test modules' tests in an evaluation nested inside the test command.
  The output that a task of that evaluation, of the check before it, or the test command itself writes outside any run is captured against the most specific node it can be tied to.

  Background:
    Given the build has the JVM test modules `app.test` and `lib.test`
    And `app.test` depends on the module `app`
    And `app.test` and `lib.test` both depend on the module `core`

  Rule: A task's output is captured against the one selected test module whose tests depend on the task
    A selected test module's tests depend on a task where the task is that module's own, such as a task the test command builds to check or run that module's tests, or where the task is upstream of that module's tests.
    Where the tests of two or more selected test modules depend on the task, or the tests of none do, the task's output is captured against the root.
    The tests of no selected test module depend on the test command's own task.

    Scenario: AC-001 Compiler output of a module upstream of one selected test module is captured against that test module
      Given Priya is running the test command on `app.test` only
      When compiling `app` writes the line `[warn] unused import`
      Then `app.test` should have the line `[warn] unused import` captured against it

    Scenario: AC-003 Compiler output of a module that two selected test modules depend on is captured against the root
      Given Priya is running the test command on `app.test` and `lib.test`
      When compiling `core` writes the line `[warn] deprecated API`
      Then the root should have the line `[warn] deprecated API` captured against it

  Rule: Output that the check writes before the consolidation starts is captured once the consolidation starts
    Before any test starts, the test command checks each selected JVM test module.
    The test command holds the check's output until the consolidation starts, then captures each line against the node that any other output of the same task is captured against.
    Mill's console does not show the check's output while the check runs.
    Where the test command stops before the consolidation starts, the test command writes the check's output to Mill's console.

    Scenario: AC-005 Output of the check of a selected test module is captured against that module
      Given Priya is running the test command on `app.test` and `lib.test`
      When checking `app.test` writes the line `resolving app.test`
      Then `app.test` should have the line `resolving app.test` captured against it

    Scenario: AC-006 Output of the check reaches Mill's console where the test command fails before the consolidation starts
      Given the default test arguments of `app.test` hold `-Q`, an argument that ScalaTest does not recognise
      And checking `app.test` writes the line `resolving app.test`
      When Priya runs the test command on `app.test`
      Then Mill's console should show the line `resolving app.test`

  Rule: Captured output is withheld from Mill's console
    The consolidation starts once the test command has checked each selected JVM test module, before any test starts.
    The consolidation ends once every run has ended, before the test command writes the consolidated output.
    Output written after the consolidation ends is not captured, and reaches Mill's console.

    Scenario: AC-004 A compile warning written while the tests run is withheld from Mill's console
      Given Priya is running the test command on `app.test`
      When compiling `app.test` writes the line `[warn] unused import`
      Then Mill's console should not show the line `[warn] unused import` outside the consolidated output

    Scenario: AC-007 Output written after the consolidation ends reaches Mill's console
      Given the consolidation of Priya's test command on `app.test` has ended
      When the test command writes the line `closing 2 test workers`
      Then Mill's console should show the line `closing 2 test workers`

  Rule: Mill's own lines reporting that a task of the nested evaluation failed are neither shown on Mill's console nor captured
    Mill writes one such line, such as `app.test.compile task failed`, for each named task of the nested evaluation that fails.
    The failure attached to the module carries what that line reports.

    Scenario: AC-008 Mill's line that a compile failed is withheld from Mill's console
      Given Priya is running the test command on `app.test`
      When compiling `app.test` fails
      Then Mill's console should not show the line `app.test.compile task failed`

    Scenario: AC-009 Mill's line that a compile failed is not captured
      Given Priya is running the test command on `app.test`
      When compiling `app.test` fails
      Then `app.test` should not have the line `app.test.compile task failed` captured against it

  Rule: A captured line is the text that the task wrote
    Mill's console shows each line of a task's output after a prefix naming the task, such as `[12/40] app.compile`, and may colour the line.
    A task such as a compile may also write colour codes itself.
    A captured line keeps neither Mill's prefix nor any colour codes.

    Scenario: AC-002 A line that Mill's test runner writes outside any run is captured without Mill's prefix
      Given Priya is running the test command on `app.test`
      And Mill prefixes each line of the task that runs the tests of `app.test` with `[12/40] app.test`
      When Mill's test runner writes the line `starting 2 test workers` for `app.test` outside any run
      Then `app.test` should have the line `starting 2 test workers` captured against it

  Rule: A line is captured only where Mill's console would have shown it
    Mill's log level decides which lines Mill's console would have shown.
    A debug line, for example, is captured only where Mill runs with `--debug`.

    Scenario: AC-010 A debug line is captured where Mill shows debug output
      Given Priya is running the test command on `app.test` with Mill's debug output on
      When compiling `app.test` writes the debug line `3 sources invalidated`
      Then `app.test` should have the line `3 sources invalidated` captured against it

    Scenario: AC-011 A debug line is not captured where Mill hides debug output
      Given Priya is running the test command on `app.test` with Mill's debug output off
      When compiling `app.test` writes the debug line `3 sources invalidated`
      Then `app.test` should not have the line `3 sources invalidated` captured against it
```

### Epic coverage

| Epic requirement | Covered by                     |
|------------------|--------------------------------|
| R-087            | AC-002, AC-003                 |
| R-097a           | AC-001, AC-003, AC-004, AC-005 |
| R-097b           | AC-001, AC-002, AC-003, AC-005 |
