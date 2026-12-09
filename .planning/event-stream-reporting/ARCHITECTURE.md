# Event-stream test reporting for Mill: architecture

Decisions: [ARCHITECTURE-DECISIONS.md](ARCHITECTURE-DECISIONS.md).

## Summary

Every run that `scalatest/test` starts must get its events, test structure and captured output out of its process on the JVM, Scala.js and Native, while the build tool still receives ScalaTest's test-interface events for what runs (`SPECIFICATION.md` R-051). With the emitter off, every reporter and the build tool must receive exactly what ScalaTest 3.2.20 sends them (`SPECIFICATION.md` R-151, R-152). The test classes a process was assigned must be known even where it dies before it sends anything. One Mill command must consolidate what every run sends, while Mill's own test tasks behave as they do without the plugin on every supported Mill release.

## Parts

- [ARCHITECTURE-MODULES.md](ARCHITECTURE-MODULES.md) — the three deployable units, ScalaTest core, the consolidation library and the Mill plugin, and the parts of each.
- [ARCHITECTURE-APIS.md](ARCHITECTURE-APIS.md) — the boundaries between the emitter and the Mill plugin, and between the Mill plugin and the consolidation library.
- [ARCHITECTURE-DATA-FLOW.md](ARCHITECTURE-DATA-FLOW.md) — how `scalatest/test` checks and runs each module's tests, and how each run's events and output reach the consolidated output.
- [ARCHITECTURE-EXTERNAL-SYSTEMS.md](ARCHITECTURE-EXTERNAL-SYSTEMS.md) — Mill, the Scala.js and Native test adapters, and the tools that launch runs without the runner argument, with the Mill API and internals `scalatest/test` and a `ConsolidatedTest` module depend on.
