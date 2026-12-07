# Filtering characters on JSON output

Scale: feature.

## Summary

The test command accepts filtering characters on an `-fJ`. Without this feature, those filtering characters would leave that `-fJ`'s JSON output unchanged. An agent reading the JSON output of a large test command would then read every succeeded test and every info and markup message to find what failed. This feature makes the filtering characters on an `-fJ` omit nodes and messages from the JSON output in the file that `-fJ` names, as they omit them from the human-readable output. This feature also makes the JSON output record which filtering characters it was written with.

## Plan

[Plan: Filtering characters on JSON output](https://github.com/jamesgorman2/scalatest/issues/418)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this document.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the human-readable and JSON writers share one rule for what the filtering characters omit.
- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. § Epic coverage cites the epic specification's requirements.

## Scope

- The JSON output omits nodes and messages as the Feature **Filtering characters on JSON output** states.
- The JSON root records the filtering characters applied as the key `filteringCharacters`. The key's value is an array of one or more strings, one per filtering character, in the order `c`, `x`, `e`, `o`, `m`, `r`. The key is absent where no filtering character was applied.
- `mill-plugin/consolidated.schema.json` `$defs/root` and `mill-plugin/JSON.md` § Root gain `filteringCharacters`.
- `mill-plugin/JSON.md` states that the filtering characters of an `-fJ` omit nodes and messages, and references `mill-plugin/README.md` § Running the test command. `mill-plugin/JSON.md` also states that a run's `summary` (§ Run node, § Summary) counts every test, whatever the filtering characters omit.
- `mill-plugin/README.md` § Running the test command:
  - The **Filtering characters** item applies to an `-fJ` as well as to an `-o` or `-f` with `H`. Its statement that the summary line still counts every suite and test stays specific to the human-readable output.
  - The **`-fJ <path>`** item states that filtering characters omit what the **Filtering characters** item states, and that formatting characters leave the JSON output unchanged. The item also states that each file named by an `-fJ` with the same filtering characters holds the same JSON output.

## Acceptance criteria

```gherkin
Feature: Filtering characters on JSON output

  Rule: Each filtering character omits the nodes and messages it names

    Scenario Outline: AC-001 A filtering character omits each node it names
      Given <kind> `<name>` of suite `StackSpec` has the outcome <outcome>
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

    Scenario Outline: AC-003 A <kind> named by a filtering character keeps its outcome where a node beneath it is kept
      Given <kind> `<name>` of suite `HeapSpec` has the outcome <outcome>
      And <kind> `<name>` holds only <child>
      When the consolidation writes the JSON output with the filtering character `<character>`
      Then the JSON output should show <kind> `<name>` as <outcome>

      Examples: Each kind of node kept as a header
        | character | kind  | name       | outcome   | child                     |
        | r         | scope | A heap     | pending   | the failed test `shrinks` |
        | c         | test  | runs inner | succeeded | suite `InnerSpec`         |

    Scenario: AC-004 A pending scope kept as a header is shown without its alert under `r`
      Given scope `A heap` of suite `HeapSpec` is pending
      And test `shrinks` in scope `A heap` failed
      And scope `A heap` sent the alert `heap resized`
      When the consolidation writes the JSON output with the filtering character `r`
      Then the JSON output should not show the alert `heap resized`

  Rule: A scope that has not failed is omitted where it holds child scopes or tests and filtering characters omit them all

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
      And scope `A repo` holds only test `saves`
      And test `saves` succeeded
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
      And suite `CalculatorSuite` holds only test `adds`
      And test `adds` succeeded
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should show <node>

      Examples: Nodes that filtering characters never omit
        | node kind | node                    |
        | module    | module `core.test`      |
        | run       | run 1 of `core.test`    |
        | suite     | suite `CalculatorSuite` |

  Rule: A run's summary counts every test whatever filtering characters omit

    Scenario: AC-010 A run's summary counts the succeeded test omitted under `c`
      Given run 1 of `core.test` ran only test `adds`
      And test `adds` succeeded
      And run 1 reported a summary counting 1 succeeded test
      When the consolidation writes the JSON output with the filtering character `c`
      Then the JSON output should show run 1's summary counting 1 succeeded test

  Rule: The JSON output records the filtering characters it was written with

    Scenario: AC-011 The JSON output records the filtering characters it was written with in their fixed order
      When the consolidation writes the JSON output with the filtering characters `o` and `c`
      Then the JSON output should record the filtering characters `c` then `o` as applied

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
| R-127a           | AC-001, AC-002, AC-003, AC-004             |
| R-127b           | AC-005, AC-006, AC-007, AC-008, AC-009     |
| R-138            | AC-013                                     |
| R-139            | AC-013                                     |
| R-028            | AC-010, AC-011, AC-012                     |
