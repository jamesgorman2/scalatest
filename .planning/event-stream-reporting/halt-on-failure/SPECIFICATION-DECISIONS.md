# Decisions of the `--halt-on-failure` specification

The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## A halt keeps the waiting test classes of running modules from starting, not only other modules.

**Alternatives**

- Stopping only modules that have not started lets a long module that fails early run to its end, and lets every other running module do the same.
- Stopping when the failed module ends, as Mill's fail-fast does, stops nothing where Mill has dispatched the other modules by then, as it does under its default `testParallelism`.

**Reasoning** The user asks for the halt to learn of a failure early, so once `scalatest/test` is told of one, no work that has yet to start is worth starting.

**Costs** A module can end with only some of its test classes run, and which ones depends on timing.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## What a halt kept from starting is not run, and is not a failure.

**Alternatives**

- Attaching a failure to each module that did not start names modules in the failure of `scalatest/test` that have nothing wrong with them.
- Reporting such a node as aborted, as a registered test that never ran is reported, gives an expected result and an unexpected one the same form.

**Reasoning** The user asked for these nodes not to run, so the consolidated output informs the user of them. The failure that caused the halt already fails `scalatest/test`.

**Costs** A reader that looks only at which nodes failed does not see that coverage is incomplete.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## A failed check stops the remaining checks, though a module that `scalatest/test` cannot run may then go unreported.

**Alternatives** Finishing every check before halting names each module that cannot run, but starts work after a failure is known.

**Reasoning** A check is work like any other, so the halt applies to it. The next `scalatest/test` checks the module once the failure is fixed.

**Costs** The user may fix one failure only to have `scalatest/test` refuse another module on the next command.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---
