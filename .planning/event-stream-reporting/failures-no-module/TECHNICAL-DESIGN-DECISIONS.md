The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## This feature's acceptance criteria are verified by unit tests against a runner with no Mill dependency, rather than by integration tests.

**Alternatives**

- Integration tests against fixture builds have no real Mill trigger for several of the failure sources, and a slow test that waits for Mill to fail adds no information over a stub returning the failure.
- Faking Mill's `Evaluator` in `plugin.test` needs `mill-core-api` in the unit tests, and `Evaluator` is large and built by reflection (`FailFastOffEvaluator`), while `Evaluator.Result` and `EvaluatedTasks` have private constructors.

**Reasoning** The catch-and-write path is what this feature adds. A stub gives the same information as Mill failing, faster.

**Costs** The tests encode the plugin's belief about how Mill reports failures. The thin adapter in `TestCommand` is covered only by the existing integration tests.

**Settled by** [How the acceptance criteria make a failure that belongs to no module occur](https://github.com/jamesgorman2/scalatest/issues/290).

---
