# Filtering characters on JSON output: technical design

## Summary

The human-readable writer decides what the filtering characters omit inside `HumanReadableOutput.nodeLines`, in the same pass that renders lines. The JSON writer must make the same decisions (`SPECIFICATION.md` § Acceptance criteria, Feature **Filtering characters on JSON output**). This design moves the decisions into one component that both writers read, so that a node is omitted or kept as a header by one rule in both outputs.

## Components

### Filtering of the node tree (new)

A component in `org.scalatest.consolidation`, private to the package, that owns every rule of what the filtering characters omit. `FilteringCharacter.names` stays the test of whether one character names one node or message; this component applies it to the tree.

- **Responsibility.** Given a set of `FilteringCharacter` and one suite, scope or test (`AssembledNode`), decides whether the node is omitted, kept as a header or kept. For a kept node, it gives the messages that are shown and the decision for each child. Given a run's output, it gives that output less each message a filtering character names, keeping captured lines.
- **Public API.** Its result for a node is either omitted or the kept node, which carries:
  - the `AssembledNode` itself, unchanged, so each writer reads the node's outcome and `failed` as Consolidation built them (`../ARCHITECTURE-MODULES.md` § Consolidation library, **Writers**);
  - whether the node is kept as a header;
  - the node's shown messages: none for a header, otherwise its messages less those a filtering character names;
  - one entry for each of the node's children, in the children's order, holding that child's result, omitted or kept.

  The children's entries keep every child, omitted ones included, because a `PlacedMessage` places a message by `childrenBefore`, the count of all the node's children before it. The human-readable writer places messages between children by that count. The JSON writer writes the kept children alone.
- **Rules it owns.** `SPECIFICATION.md` § Acceptance criteria, the Rules **Each filtering character omits the nodes and messages it names**, **A node that a filtering character names is kept as a header where a node beneath it is kept**, **A scope that has not failed is omitted where filtering characters omit all its child scopes and tests** and **Modules, runs and suites are kept whatever filtering characters omit beneath them**. The rules are those that `HumanReadableOutput.nodeLines` applies now; the decisions are made bottom-up, because whether a node is kept as a header or omitted depends on whether any child is kept.
- **Collapsed nodes.** The component decides for the children of a collapsed node (`AssembledExecution.isCollapsed`) as for any other node. The human-readable writer still does not show those children. A collapsed node's own decision does not depend on its children: a collapsed node is aborted or not run, so no character names it and it has failed. The human-readable output is therefore unchanged.

### `HumanReadableOutput` (changed)

`nodeLines` renders a node from the component's result in place of deciding. It keeps what is particular to the human-readable output: collapsed nodes, the not-run count line, colour and the placement of messages between children. `HumanReadableWriter` and the human-readable output do not change at any outside surface.

### `JsonOutput` and `JsonWriter` (changed)

- `JsonWriter` takes a set of `FilteringCharacter`, empty by default, as `HumanReadableWriter` does. It takes no formatting characters, so a caller cannot give it any (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Write**).
- `JsonOutput` writes each run's top-level suites, and each kept node's `contents`, from the kept results alone. A kept node's `output` holds its shown messages and is absent where none is shown. A run's `output` comes from the component's filtered run output.
- `JsonOutput` writes each node's `failed`, and each run's `testCount` and `summary`, from the unfiltered node and event stream, as now (`SPECIFICATION.md` AC-010).
- `JsonOutput` writes the root's `filteringCharacters` in the order of `FilteringCharacter.values`, which is `c`, `x`, `e`, `o`, `m`, `r`. It never takes the order from the set it is given, because a set's iteration order is not fixed, and the same characters in any order must give the same output (`SPECIFICATION.md` § Scope; AC-011, AC-012).

### `OutputCharacters` and `ConsolidatedOutputFiles` (changed)

- `OutputCharacters` builds a JSON writer with its own filtering characters, as it builds a human-readable writer.
- `ConsolidatedOutputFiles` builds each `-fJ`'s writer from that `-fJ`'s `OutputCharacters` (`SPECIFICATION.md` AC-013). It stays free of Mill and os-lib types, so that AC-013 can be bound there in `plugin.test`, in process.
- The seam to each output file is `ConsolidatedOutputTarget`, as now. It passes the writer's text to the file and holds no filtering logic.
