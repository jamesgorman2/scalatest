The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## After a failure that belongs to no module, the test command waits for each started module's tests to end before it writes the consolidated output.

**Alternatives**

- Ending each run still open when the test command catches the failure needs a library call to end a run from outside `Consolidation.addRun`, and it leaves the run's open suites, scopes and tests unaborted until `../ROADMAP.md` § 8. JVM runs that do not complete is built.

**Reasoning** `Consolidation.end` throws while any run's event stream is open (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`, `RunFeed.assembled`). The plugin owns each module's run-task body, so it can wait for that body to return with no library change. Waiting also gives every started module its full results.

**Costs** A started module whose tests never end keeps the test command waiting, as it does today. A failure after which waiting would need non-trivial work gets no consolidated output.

**Settled by** [Wait for started modules' tests, or end open runs at the catch?](https://github.com/jamesgorman2/scalatest/issues/289)

---
