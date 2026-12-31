# Architecture decisions: the consolidation library and the modules

Decisions behind `../ARCHITECTURE.md` on what the consolidation library takes, builds on and decides, and how the fork's artifacts are built and published, oldest first.

## The consolidation library takes each run's event stream, not its test event log.

**Alternatives** Reading test event logs, live or as recorded files, ties the library to the transport, and recording an event log outside Mill needs a supported way to turn the emitter on there: new public surface on `Runner` and the `Framework`, bound by `../SPECIFICATION.md` R-150 to R-152 and R-004.

**Reasoning** Separating decoding from consolidation lets any front end in this fork, live under Mill or reading files, feed the same library, so the library never knows whether an event log was live or recorded.

**Costs** Every front end must turn event logs into event streams. This epic does not give a supported way outside Mill to produce an event log.

**Settled by** [What is the contract between the emitter and the consolidation library?](https://github.com/jamesgorman2/scalatest/issues/24).

---

## The consolidation library builds on scalatest-core.

**Alternatives** A standalone library with its own event-stream model needs the plugin to translate every decoded event stream into that model.

**Reasoning** A test event log is read only by the release that wrote it (`event-log-contract.md` "A test event log is read only by the release of this fork that wrote it."), so one codec in core serves both the emitter and the plugin's event log reading without version skew, and the event stream it decodes is already in core's form.

**Costs** Core's internals carry the library's needs, and the plugin loads scalatest-core's JVM build into Mill's JVM.

**Settled by** [What are the epic's components, and how does data flow between them?](https://github.com/jamesgorman2/scalatest/issues/31).

---

## The consolidation library's human-readable output is formatted by scalatest-core's formatting.

**Alternatives** A renderer of the library's own can diverge from the ScalaTest formatted names `../SPECIFICATION.md` R-106a prints.

**Reasoning** Core's formatting is what produces ScalaTest's formatted names, so sharing it keeps the human-readable output's labels as R-106a requires.

**Costs** Core's formatting must serve decoded events as well as live ones, and the existing reporters' output must stay unchanged through that change (`../SPECIFICATION.md` R-151).

**Settled by** [What are the epic's components, and how does data flow between them?](https://github.com/jamesgorman2/scalatest/issues/31).

---

## The Mill plugin is built by its own Mill build in this repo.

**Alternatives** An sbt subproject of the existing build keeps one build, but no known Mill 1.x plugin is built with sbt, and Mill's testkit, its `Task` and `Discover` macros and its plugin artifact naming are untried under sbt.

**Reasoning** A Mill build meets the Scala version and testkit needs in `../ARCHITECTURE-MODULES.md` § Mill plugin the way every known Mill 1.x plugin does.

**Costs** Two builds are kept in step, and a release must publish scalatest-core and the consolidation library before it builds the plugin. The plugin's build also compiles the Windows Scala.js launcher, with a C toolchain that targets Windows, to ship in the plugin jar.

**Settled by** [What are the epic's components, and how does data flow between them?](https://github.com/jamesgorman2/scalatest/issues/31).

---

## Every artifact of this fork is published under Maven group `com.edc`, not upstream's `org.scalatest`.

**Alternatives**

- Keeping `org.scalatest` gives a fork release the coordinates of upstream's release of that version, such as `org.scalatest:scalatest` 3.2.20, so a build cannot tell which of the two it resolved, and, against any other upstream version, conflict resolution silently evicts one of the two.
- Renaming the artifacts under `org.scalatest` also separates the coordinates, but publishes under a group this fork does not own, which Maven Central does not accept.

**Reasoning** A test module must test with this fork's release for `scalatest/test` to run it (`../SPECIFICATION.md` R-167). Under a group of its own, the fork's artifacts stay on a module's resolved classpath whatever else the module resolves, and their coordinates alone tell them from upstream's.

**Costs** A build that also resolves upstream ScalaTest gets both jars on one classpath, and each class of their shared `org.scalatest` packages loads from whichever jar comes first.

**Settled by** [What is the plugin's user-facing surface?](https://github.com/jamesgorman2/scalatest/issues/61).

---

## The consolidation library, not the Mill plugin, decides whether `scalatest/test` has failed.

**Alternatives** Having `RunEvent` expose each event's facts, so that the plugin derives the result, repeats in the plugin the rules by which the library decides how each run ended (`../SPECIFICATION.md` R-098d, R-102), and widens what the plugin sees of core's events.

**Reasoning** For its output the library already decides whether each node failed (`../SPECIFICATION.md` R-046c), which is all that R-137 turns on. Deciding R-137 there keeps one reading of the rule by which a node fails, so the result of `scalatest/test` cannot disagree with the output, and the plugin does not derive a result from any event.

**Costs** The library does more than write output.

**Settled by** [How does the test command learn whether a run reported a failure, and whether its stream ended without a runEnded event?](https://github.com/jamesgorman2/scalatest/issues/103).

---

## The fork's sbt build compiles with Scala 3.3.8 on every runtime.

**Alternatives**

- Scala 3.9.0, the version the fork's consumer builds with, has an unknown cost in the macros of Scalactic and ScalaTest, and raises the JDK the artifacts need.
- The compilers upstream 3.2.20 builds with, Scala 3.1.3 on the JVM and Scala.js and 3.3.3 on Native, serve only modules on Scala 3.1 and 3.2, which `../SPECIFICATION.md` § Scope does not cover, and would restrict the emitter's and the codec's sources, which both compilers compile, to Scala 3.1's language.
- Scala Native 0.5.10, the version upstream 3.2.20 builds with, does not have a Scala 3.3.8 library (its newest `scala3lib_native0.5_3` for the 3.3 line is `3.3.7+0.5.10`), so keeping it puts Scala 3.3.7 on Native and 3.3.8 elsewhere.

**Reasoning** Upstream's 3.3 line, whose sources are near-identical to these, builds with Scala 3.3.8, so these sources are known to compile on it. A module on a later Scala 3 version, such as 3.9.0, uses a library built with 3.3.8 unchanged. On Native the build uses Scala Native 0.5.12: `scala3lib_native0.5_3` for Scala 3.3.8 is published only as `3.3.8+0.5.12`. The artifacts keep the `native0.5` suffix, so MiMa still compares them with upstream's.

**Costs** A module on Scala 3.1 or 3.2 (JVM or Scala.js), or on Scala.js before 1.20.2, cannot use the fork's artifacts as it can upstream's, and the emitter, the codec and the consolidation library cannot use any Scala syntax or library API later than 3.3. A problem MiMa reports against upstream's jars, built with older compilers, can come from the compiler and not from the fork's sources.

**Settled by** [What binary compatibility does the fork promise, given its base is upstream 3.3.0-alpha.2?](https://github.com/jamesgorman2/scalatest/issues/107).

---

## The library's caller gives the clock and decides when the root and each module start and end, and those times are not held in any test event log.

**Alternatives**

- Writing the root's and a module's times into a run's test event log ties them to one run, though a module can have several runs or none, and the root is outside every run.
- The caller passing each time as a value, in the calls that start and end the consolidation and each module, leaves the library's timing set by whatever the caller passes, so a test cannot drive and check that timing through the library itself.

**Reasoning** Only `scalatest/test` sees when the consolidation and each module's tests start and end, and `scalatest/test` is the library's caller. The library reads the caller's clock in the operations the caller calls at those moments, so the test event log stays a record of one run alone, and a test drives the library's timing through the clock that the test gives the library.

**Costs** A caller replaying test event logs gets a root timed by when it replays them, not by when the runs ran, and modules without times unless it starts or ends them.

**Settled by**

- [Plan: consolidated JSON output](https://github.com/jamesgorman2/scalatest/issues/140).
- [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

---

## The consolidation library, not Mill's per-worker results, tells `scalatest/test` whether a test result reached a module.

**Alternatives** Reading the results that Mill's test-runner subprocess call returns for each worker, from the worker's `out.json`, keeps a second source of test facts beside the consolidation for one check: whether the module gave a test result.

**Reasoning** The library already knows from each run's event stream which tests and suites the run reported, so it answers whether any of them reached a module without a second reading of the module's runs. The plugin uses that answer, among other facts, to decide whether the module gives no test result (`../SPECIFICATION.md` § Running the tests). The plugin attaches a failure to such a module, or records that no tests matched in it, so the module's node in the consolidation still shows whether the module failed (`../SPECIFICATION.md` R-098e, R-178).

**Costs** The answer can differ from the one Mill's results give: where ScalaTest's `SuiteSortingReporter` drops a helper suite's events before they reach Mill, the library can count a test result where Mill's results have none, so `scalatest/test` can pass a module where Mill's `testOnly` fails it.

**Settled by** [Class globs and framework arguments - Where the no-test-result check reads from](https://github.com/jamesgorman2/scalatest/issues/218).

---

## The consolidated test result state gives each node's outcome, and whether the node failed, and the writers only write them.

**Alternatives** Leaving the writers to derive the outcome from a node's failures, and whether a node failed from the nodes below it, states each rule once in each writer and leaves a caller nothing to read but an output.

**Reasoning** Each rule then has one owner, so every output shows the node's outcome and whether the node failed as the node carries them, and the result of `scalatest/test` rests on the same record of whether the node failed (`../SPECIFICATION.md` R-046c, R-137). A caller can read both from the tree that every output is written from.

**Costs** A run's outcome moves off core's `RunOutcome` onto `NodeResultState`, which gains `Stopped`, a value that only a run takes.

**Settled by**

- [Which acceptance criteria that existing tests already prove does the spec keep?](https://github.com/jamesgorman2/scalatest/issues/356).
- [When does a node fail?](https://github.com/jamesgorman2/scalatest/issues/358).

---

## The library gives its whole state as an immutable snapshot, which a caller can read at any time.

**Alternatives**

- Giving the state only once the consolidation has ended leaves `scalatest/test` unable to learn, while other modules' tests are still running, whether a module has failed or has a test result (`../SPECIFICATION.md` R-178, R-184).
- One Boolean for the result reads as passed before the consolidation ends, where false means only that nothing has failed yet.
- A separate read for each fact, such as a module's outcome, states the outcome rule and the rule by which a node fails a second time, so what a caller reads could differ from what is written.
- A writer that takes the consolidation's lock stops every run from being recorded while it writes.
- A read that takes no lock needs a second copy of everything recorded, in types that match the state's own.
- Reading the JSON output proves the JSON writer, which library tests already prove, not the consolidation's state that `../SPECIFICATION.md` R-098e and R-046c govern.

**Reasoning** Every output is written from the same `ConsolidatedTestResultState` that a caller reads, and each node in it gives its outcome and whether it failed, so what a caller reads is what the outputs show. Whether the consolidation has ended and whether anything has failed are independent facts, so the state gives each on its own. A snapshot does not change, so every fact that a caller reads from one agrees with the others, whatever is recorded meanwhile.

**Costs**

- `ConsolidatedTestResultState`, every node's state type and `NodeResultState` are in the library's public API. That API then fixes every node's outcome values, `NodeResultState.NotRun` and `NodeResultState.Stopped` included, and not only those of the root and a module.
- A snapshot can be out of date as soon as it is read, so a caller that must check and write in one step needs an operation of the library's own, as `ConsolidatedTestResultStateBuilder.addToModuleOrRoot` is.
- A read can build again the suites of a run that has changed since the last read. The suites of every other run are reused. Recording waits while the read builds them.

**Settled by**

- [Which acceptance criteria that existing tests already prove does the spec keep?](https://github.com/jamesgorman2/scalatest/issues/356).
- [When does a node fail?](https://github.com/jamesgorman2/scalatest/issues/358).
- [`--halt-on-failure` - Record in the state builders, without a second model](https://github.com/jamesgorman2/scalatest/issues/485).
- per conversation

---

## The consolidation library, not the Mill plugin, decides what became of each test class that no run reported as a suite.

**Alternatives**

- If the plugin decided, and gave the library each such class with its reason, the plugin would have to read back from the library what each run recorded, and to repeat the rules by which the library decides what ran and how each run ended.
- The library reading Mill's claim files itself ties it to a layout that Scala.js and Native modules do not have.

**Reasoning** What became of a class depends on facts from both sides: only the plugin knows which workers the class was assigned to, and the library already decides, from each run's event stream, what those workers' runs started on and how the runs ended. The plugin gives its facts without interpreting them, so one rule in one place gives every reason for *not run*, `--halt-on-failure` included (`../SPECIFICATION.md` R-186). A Scala.js or Native module gives the same facts from its one process, and needs no rule of its own.

**Costs** The plugin must give the library every worker's assigned test classes even where every class ran. It must also say when a module's last worker has ended, because until then a class that is waiting looks the same as one that could not start.

**Settled by** [Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491).

---
