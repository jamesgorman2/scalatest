# Filtering characters on JSON output: specification decisions

The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## The JSON root records which filtering characters its output was written with.

**Alternatives**

- Recording nothing leaves a reader unable to tell a filtered file from a full one, so a count over a filtered tree counts only the nodes left.
- Marking each node that lost children or output adds a key, and a test of that key, to every node kind, and gives little beyond the root's record and each run's `summary`.

**Reasoning** One key on the root tells a reader whether nodes and messages were omitted, and by which filtering characters. The reader therefore knows which kinds of node a count over the tree misses. Each run's `summary` keeps ScalaTest's counts, so a reader that needs the true counts still has them.

**Costs** A node alone does not say whether anything beneath it was omitted. A reader must check the root's record and know what each filtering character omits.

**Settled by** [Plan: Filtering characters on JSON output](https://github.com/jamesgorman2/scalatest/issues/418).

---
