# Filtering characters on JSON output

Scale: feature.

## Summary

The test command accepts filtering characters on an `-fJ`, but they leave its JSON output unchanged. An agent reading the JSON output of a large test command therefore reads every succeeded test and every info and markup message to find what failed. This feature makes the filtering characters on an `-fJ` omit nodes and messages from that file's JSON output as they omit them from the human-readable output, and makes the JSON output record which filtering characters it was written with.

## Plan

[Plan: Filtering characters on JSON output](https://github.com/jamesgorman2/scalatest/issues/418)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this document.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how both writers share the decisions on what the filtering characters omit.
- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.

Terms are defined in `.docs/ubiquitous-language.md`. The human-readable output's filtering, which this feature applies to the JSON output, is defined by `mill-plugin/README.md` § Running the test command, the **Filtering characters** item.

## Scope

- The consolidation library's JSON writer takes the filtering characters of the `-fJ` that names its output (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Write**). The Mill plugin gives each `-fJ`'s JSON writer the filtering characters of that `-fJ` alone.
- The JSON output omits nodes and messages as the Feature **Filtering characters on JSON output** states. An omitted node's `output` is omitted with it. A node kept as a header is written without its `output`.
- The JSON root records the filtering characters applied, as the key `filteringCharacters`: an array of one or more strings, each one filtering character, in the order `c`, `x`, `e`, `o`, `m`, `r`. The key is absent where no filtering character was applied. The order does not depend on the order of the characters in the `-fJ`, so `-fJoc` and `-fJco` write the same JSON output.
- `mill-plugin/consolidated.schema.json` `$defs/root` and `mill-plugin/JSON.md` § Root gain `filteringCharacters`.
- `mill-plugin/JSON.md` states that the filtering characters of the `-fJ` omit nodes and messages, referencing `mill-plugin/README.md` § Running the test command, and that a run's `testCount` and `summary` (§ Run node, § Summary) count every test whatever the filtering characters omit.
- `mill-plugin/README.md` § Running the test command:
  - The **Filtering characters** item applies to an `-fJ` as well as to an `-o` or `-f` with `H`. It states that, in the JSON output, an omitted node's `output` is omitted with it and a node kept as a header is written without its `output`. Its statement that the summary line still counts every suite and test stays specific to the human-readable output.
  - The **`-fJ <path>`** item states that filtering characters omit what the **Filtering characters** item states, and that formatting characters leave the JSON output unchanged. It states that each `-fJ` file with the same filtering characters holds the same JSON output.

## Acceptance criteria

```gherkin
Feature: Filtering characters on JSON output

  Rule: Each filtering character omits the nodes and messages it names

    Scenario Outline: AC-001 A filtering character omits each node it names
      Given <kind> `<name>` of suite `StackSpec` is <outcome>
      And <kind> `<name>` holds no suite, scope or test
      When the consolidation writes the JSON output with the filtering character `<character>`
      Then the JSON output should not show <kind> `<name>`

      Examples: Each node a filtering character names
        | character | kind  | name    | outcome   |
        | c         | test  | pushes  | succeeded |
        | x         | test  | peeks   | ignored   |
        | e         | test  | clears  | pending   |
        | r         | scope | A queue | pending   |

    Scenario Outline: AC-002 A filtering character omits each message it names
      Given the <kind> `<text>` was sent <place>
      When the consolidation writes the JSON output with the filtering character `<character>`
      Then the JSON output should not show the <kind> `<text>`

      Examples: Each message a filtering character names
        | character | kind   | text        | place                                          |
        | o         | info   | checked     | in the failed test `pops` of suite `StackSpec` |
        | m         | markup | *all added* | in run 1 of `core.test`, outside any suite     |

  Rule: A node that a filtering character names is kept as a header where a node beneath it is kept

    Background:
      Given scope `A heap` of suite `HeapSpec` is pending
      And test `shrinks` in scope `A heap` failed

    Scenario: AC-003 A pending scope holding a failed test keeps its outcome under `r`
      When the consolidation writes the JSON output with the filtering character `r`
      Then the JSON output should show scope `A heap` as pending

    Scenario: AC-004 A pending scope kept as a header is shown without its alert under `r`
      Given scope `A heap` sent the alert `heap resized`
      When the consolidation writes the JSON output with the filtering character `r`
      Then the JSON output should not show the alert `heap resized`

  Rule: A scope that has not failed is omitted where filtering characters omit all its child scopes and tests

    Scenario: AC-005 A scope whose only child scope is omitted is itself omitted under `c`
      Given scope `A set` of suite `StackSpec` holds only scope `when empty`
      And scope `when empty` holds only test `has size 0`
      And test `has size 0` succeeded
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should not show scope `A set`

    Scenario: AC-006 A scope that sent an info is omitted where its only test is omitted under `c`
      Given scope `A set` of suite `StackSpec` holds only test `has size 0`
      And test `has size 0` succeeded
      And scope `A set` sent the info `built`
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should not show scope `A set`

    Scenario: AC-007 A failed scope is kept where its tests are all omitted under `c`
      Given scope `A repo` of suite `RepoSpec` has failed
      And every test in scope `A repo` succeeded
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should show scope `A repo`

    Scenario: AC-008 A scope with no child scope or test is kept under `c`
      Given scope `A queue` of suite `StackSpec` holds no scope or test
      And scope `A queue` has no outcome
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should show scope `A queue`

  Rule: Modules, runs and suites are kept whatever filtering characters omit beneath them

    Scenario Outline: AC-009 A <node kind> holding only omitted tests is kept under `c`
      Given run 1 of `core.test` ran only suite `CalculatorSuite`
      And every test of suite `CalculatorSuite` succeeded
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should show <node>

      Examples: Nodes that filtering characters never omit
        | node kind | node                    |
        | module    | module `core.test`      |
        | run       | run 1 of `core.test`    |
        | suite     | suite `CalculatorSuite` |

  Rule: A run's summary counts every test whatever filtering characters omit

    Scenario: AC-010 A run's summary counts the succeeded tests omitted under `c`
      Given run 1 of `core.test` ran 2 tests, which both succeeded
      And run 1 reported a summary counting 2 succeeded tests
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should show run 1's summary counting 2 succeeded tests

  Rule: The JSON output records the filtering characters it was written with

    Scenario: AC-011 The JSON output written under `c` records `c`
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should record the filtering character `c` as applied

    Scenario: AC-012 The JSON output written without filtering characters records none
      When the consolidation writes the JSON output with no filtering character
      Then the JSON output should record no filtering character as applied
```

```gherkin
Feature: Filtering characters of an output argument writing JSON output

  Background:
    Given test `pushes` of suite `StackSpec` succeeded
    And Priya's test command writes JSON output to `passed.json` with the filtering character `c`

  Scenario Outline: AC-013 The <other output> in another file keeps the test that `passed.json` omits
    Given Priya's test command writes <other output> to `<other file>` with no filtering character
    When Priya's test command writes its outputs
    Then `passed.json` should not show test `pushes`
    And `<other file>` should show test `pushes`

    Examples: Other outputs of the same test command
      | other output          | other file |
      | JSON output           | all.json   |
      | human-readable output | tests.txt  |
```

### Epic coverage

| Epic requirement | Covered by                                 |
|------------------|--------------------------------------------|
| R-127a           | AC-001, AC-002, AC-003, AC-004, AC-009     |
| R-127b           | AC-005, AC-006, AC-007, AC-008             |
| R-138            | AC-013                                     |
| R-139            | AC-013                                     |
| R-028            | AC-010, AC-011, AC-012                     |
