# Filtering characters on JSON output: technical design

## Summary

Without this design, the human-readable writer would decide what the filtering characters omit, for nodes and for messages, in the same pass that renders its lines. No other writer could then read those decisions. The JSON writer must make the same decisions (`SPECIFICATION.md` § Acceptance criteria, Feature **Filtering characters on JSON output**). This design moves the decisions into one component that both writers read, so that a node or message is omitted or kept by one rule in both outputs.

## Components

### Filtering of the node tree (new)

The component sits in `org.scalatest.consolidation`, is private to the package, and owns every rule of what the filtering characters omit. `FilteringCharacter.names` stays the test of whether one character names one node or message. This component applies `FilteringCharacter.names` to the tree.

- **Responsibility.** Given a set of `FilteringCharacter` and one suite, scope or test (`AssembledNode`), the component decides whether the node is omitted or kept, and whether a kept node is a header. For a kept node, the component gives the messages that are shown and the decision for each child. Given a run's output, the component gives that output without each message a filtering character names. The component keeps every captured line of a run's output.
- **Public API.** The component's result for a node is either omitted or the kept node, which carries:
  - the `AssembledNode` itself, unchanged, so each writer reads the node's outcome and `failed` as Consolidation built them (`../ARCHITECTURE-MODULES.md` § Consolidation library, **Writers**);
  - the node's shown messages: none for a header, otherwise its messages less those a filtering character names;
  - one entry for each of the node's children, in the children's order, holding that child's result, omitted or kept.

  The children's entries keep every child, omitted ones included, because a `PlacedMessage` places a message by `childrenBefore`, the count of all the node's children before the message. The human-readable writer places messages between children by that count. The kept node does not say whether it is a header, because a header differs in each output only in showing no messages.
- **Rules it owns.** `SPECIFICATION.md` § Acceptance criteria, the Rules:
  - **Each filtering character omits the nodes and messages it names**
  - **A node that a filtering character names is kept as a header where a node beneath it is kept**
  - **A scope that has not failed is omitted where it holds child scopes or tests and filtering characters omit them all**
  - **Modules, runs and suites are kept whatever filtering characters omit beneath them**, for suites only

  The component decides bottom-up, because whether a node is kept as a header or omitted depends on whether any child is kept.
- **Collapsed nodes.** The component decides for the children of a collapsed node (`AssembledExecution.isCollapsed`) as for any other node. The human-readable writer still does not show a collapsed node's children. A collapsed node's own decision does not depend on its children. A collapsed node is aborted or not run. No filtering character names a collapsed node. A collapsed node has failed. A collapsed node's human-readable output is therefore unchanged.

### `HumanReadableOutput` (changed)

`nodeLines` renders a node from the component's result instead of deciding what to omit. `contentLines` renders the shown messages that the component gives for a node. `runLines` renders the filtered run output that the component gives for a run. `HumanReadableOutput` does not apply filtering characters itself. `HumanReadableOutput` keeps what is particular to the human-readable output: collapsed nodes, the not-run count line, colour and the placement of messages between children. `HumanReadableWriter` and the human-readable output do not change at any outside surface.

### `JsonOutput` and `JsonWriter` (changed)

- `JsonWriter` takes a set of `FilteringCharacter`, empty by default, as `HumanReadableWriter` does, and passes the set to `JsonOutput` with the root.
- `JsonOutput` asks the component for the result of each run's top-level suites and for each run's filtered output. `JsonOutput` writes each run's top-level suites, and each kept node's `contents`, from the kept results alone. A kept node's `output` holds its shown messages and is absent where none is shown. A run's `output` comes from the component's filtered run output.
- `JsonOutput` writes every module and run, whatever the component omits beneath them.
- `JsonOutput` writes each run's `summary` from the unfiltered event stream (`SPECIFICATION.md` AC-010).
- `JsonOutput` writes the root's `filteringCharacters` from the set, in the order of `FilteringCharacter.values`, never in the set's iteration order (`SPECIFICATION.md` AC-011).

### `OutputCharacters` and `ConsolidatedOutputFiles` (changed)

- The seam from the test command's arguments is unchanged: `TestCommandArguments` reads each `-fJ`'s filtering characters through `OutputArgumentKind` and `OutputCharacters.from`, which already accept filtering characters with `J`.
- `OutputCharacters.jsonWriter` builds the JSON writer with the filtering characters of its `OutputCharacters`, as `OutputCharacters.humanReadableWriter` builds the human-readable writer.
- `ConsolidatedOutputFiles` builds each `-fJ`'s JSON writer through that `-fJ`'s `OutputCharacters`, as it builds each human-readable writer (`SPECIFICATION.md` AC-013). `ConsolidatedOutputFiles` stays free of Mill and os-lib types, so that an in-process test can reach its per-file choice of writer.
- The seam to each output file is `ConsolidatedOutputTarget`, as now. `ConsolidatedOutputTarget` passes the writer's text to the file and holds no filtering logic.
