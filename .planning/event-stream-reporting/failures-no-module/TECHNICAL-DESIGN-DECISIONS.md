The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## This feature's acceptance criteria are verified by unit tests against a runner with no Mill dependency, rather than by integration tests.

**Alternatives**

- Integration tests against fixture builds have no real Mill trigger for several of the failure sources.
- Faking Mill's `Evaluator` in `plugin.test` cannot work, as a test there cannot build the `Evaluator.Result` or the `EvaluatedTasks` that the fake would return.

**Reasoning** Every rule this feature adds is decided in the runner. The Mill adapter only wraps each module's task body in its module run and lets the evaluation's throw propagate. A stub module-run dependency lets a unit test choose when the failure occurs relative to each module's tests.

**Costs** The tests encode the plugin's belief about how Mill reports failures, so the AC-013 test meets `SPECIFICATION.md` R-001 only because its stub is built that way, and does not verify R-001. The Mill adapter `MillTestCommandBuild`, where R-001 is met, is covered only by the existing integration tests.

**Settled by** [How the acceptance criteria make a failure that belongs to no module occur](https://github.com/jamesgorman2/scalatest/issues/290).

---
