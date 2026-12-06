# Failed nodes: specification decisions

The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## Under the `w` formatting character, failure adds no mark to the human-readable output.

**Alternatives**

- A text mark on each failed node's lines changes ScalaTest's `-o` layout and repeats on every node above a failed test.
- A text mark only on a node that failed through a child adds a second way of showing failure that exists only under `w`.

**Reasoning** A node with a failing outcome already shows that outcome in text, in its outcome message or its failure lines, as ScalaTest's own `-o` output does. Under `w`, the nodes above a node with a failing outcome lose only their red. A reader finds what failed from the outcome message or failure lines of the node with the failing outcome.

**Costs** Under `w`, a suite, scope, run or module that failed only through a child reads the same as one that did not fail.

**Settled by** [Plan: Failed nodes](https://github.com/jamesgorman2/scalatest/issues/391).

---
