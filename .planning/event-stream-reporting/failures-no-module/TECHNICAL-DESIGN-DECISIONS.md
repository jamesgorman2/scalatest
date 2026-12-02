The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## The tests read the outcome of the root and of a module from `Consolidation.root`, which builds the tree on each call.

**Alternatives**

- A dedicated outcome read on `Consolidation` would state the outcome rule a second time, away from the tree that the writers write, so the outcome that the tests read could differ from the outcome that the outputs show.
- Reading the JSON written to an in-memory writer proves the JSON writer's writing of the outcome, which library tests already prove, instead of the consolidation's state that `../SPECIFICATION.md` R-098e and R-098f govern.
- Building the tree once and keeping it would hold a second copy of the tree, for a read that `EndedConsolidation.write` makes once in normal running.

**Reasoning** `Consolidation.root` already builds the one tree that every output is written from. `Consolidation.root` decides each node's outcome as it builds the node, and the writers only write that outcome, so the outcome that the tests read is the outcome that the outputs show, and the rule has one owner.

**Costs** `ConsolidatedRoot`, `ConsolidatedModule` and `NodeOutcome` join the library's public API, which then fixes every node's outcome values, `NodeOutcome.NotRun` included, and not only those of the root and a module. Each read in a test builds the whole tree again, every run's assembly included.

**Settled by** [Which acceptance criteria that existing tests already prove does the spec keep?](https://github.com/jamesgorman2/scalatest/issues/356)

**See** [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) § Components § `Consolidation.root`.

---
