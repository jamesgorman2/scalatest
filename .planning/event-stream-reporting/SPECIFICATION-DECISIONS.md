# Decisions: event-stream test reporting for Mill

Decisions behind `SPECIFICATION.md`, split by topic, each part oldest first.

## Parts

- [decisions/compatibility.md](decisions/compatibility.md) — which upstream line and release the fork follows and is compared with, which Scala versions it covers, and what a reporter must receive to count as receiving what 3.2.20 sends.
- [decisions/capture-and-console.md](decisions/capture-and-console.md) — what is captured from each run, how test output is told apart from worker output, and how the console is shared with Mill.
- [decisions/test-command.md](decisions/test-command.md) — which modules, JS environments and Mill releases `scalatest/test` runs on, how it runs them and with which of a module's own arguments, on which Mill releases Mill's own test tasks and IDE launches keep their behaviour, what `scalatest/test` does not start under `--halt-on-failure`, and when `scalatest/test` fails.
- [decisions/run-that-does-not-finish.md](decisions/run-that-does-not-finish.md) — what counts as a run, what the output holds when a run's process dies, its test event log is lost or `scalatest/test` is interrupted, how the output shows what never ran, and what aborts a run that reported that it completed.
- [decisions/runs-labels-and-selectors.md](decisions/runs-labels-and-selectors.md) — which node an error or a discovery runner's output is attached to, and when the human-readable output shows a run.
- [decisions/event-log-contract.md](decisions/event-log-contract.md) — what a test event log carries, who may read it, which release ships the Mill plugin, and the consolidation library's API.
- [decisions/outputs.md](decisions/outputs.md) — which outputs the consolidation produces, how it times nodes, how it shows a node that ran more than once, and what its JSON output records.
