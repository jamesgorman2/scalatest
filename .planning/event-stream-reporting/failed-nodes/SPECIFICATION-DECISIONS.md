# Failed nodes: specification decisions

The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## Under the `w` formatting character, failure adds no mark to the human-readable output.

**Alternatives**

- A text mark on each line of a failed node, such as a prefix, changes lines that otherwise keep ScalaTest's own `-o` layout, and repeats on every node above one failed test up to its module.
- A text mark only on a node that failed through a child adds a second way of showing failure that exists only under `w`.

**Reasoning** A node with a failing outcome already shows that outcome in text, in its outcome note or its failure lines, as ScalaTest's own `-o` output does. Under `w`, only the colour on the nodes above it is lost, and a reader finds what failed from those notes.

**Costs** Under `w`, a suite, scope, run or module that failed only through a child reads the same as one that did not fail.

**Settled by** [Plan: Failed nodes](https://github.com/jamesgorman2/scalatest/issues/391).

---
