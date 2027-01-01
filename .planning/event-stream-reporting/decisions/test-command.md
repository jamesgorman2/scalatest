# Decisions: `scalatest/test` and running modules

Decisions behind `../SPECIFICATION.md` on which modules, JS environments and Mill releases `scalatest/test` runs on, how it runs them and with which of a module's own arguments, on which Mill releases Mill's own test tasks and IDE launches keep their behaviour, what `scalatest/test` does not start under `--halt-on-failure`, and when `scalatest/test` fails, oldest first.

## Under `scalatest/test`, each selected module's tests run as Mill's `testOnly` or `testForked` would run them.

**Alternatives** Holding only which tests run and their results, and leaving their processes to each feature, is cheaper to build but breaks a build whose tests rely on Mill's fork grouping, parallelism or sandbox working directory.

**Reasoning** A user who runs `scalatest/test` in place of Mill's test task expects the same tests to run in the same processes, working directory and environment (`../SPECIFICATION.md` R-053a, R-053b). There are three exceptions: a module that gives no test result ("A selected module that gives no test result fails, unless…"), the tests that do not start under `--halt-on-failure` (R-185, R-191), and a module whose test class no worker took from Mill's test queue, which Mill's test task passes (R-197).

**Costs** The plugin must take each run's output from the processes Mill's fork grouping and parallelism start, in Mill's sandbox working directory, rather than from processes it chooses because their output is easier to take, such as one worker for every module.

**Settled by** [May the Mill plugin run a module's tests in place of Mill's test task?](https://github.com/jamesgorman2/scalatest/issues/38).

---

## A run that did not complete fails `scalatest/test`, even where Mill's test task passes it.

**Alternatives** Passing or failing such a run as Mill's test task does keeps the two results alike, but lets a build whose tests never finished look green.

**Reasoning** A run that did not complete leaves tests unrun, a gap in coverage whatever ended it (`../SPECIFICATION.md` R-046c, R-137).

**Costs** A build whose Native test binary crashes passes under Mill's test task and fails under `scalatest/test` (`../research/native-stdio-wrapper.md` § 4).

**Settled by** [May the Mill plugin run a module's tests in place of Mill's test task?](https://github.com/jamesgorman2/scalatest/issues/38).

---

## `scalatest/test` fails before any test starts where a selected test module does not test with the release of this fork whose test event logs the Mill plugin reads, or runs on Scala.js in a JS environment the epic does not cover.

**Alternatives**

- Running such a module as Mill does, showing only what its processes wrote to stdout and stderr and whether it passed, supports mixed builds, but every requirement on test structure, failures and test output would need an exemption for that module.
- Skipping such a module with a warning yields a report that looks complete when it is not.
- Showing such a module with an outcome of its own (R-098e) lets the other modules run, but spends a whole test run on a command already bound to fail.

**Reasoning** Every requirement then holds for every run in the consolidated output, and the failure comes before any time is spent on tests (`../SPECIFICATION.md` R-167).

**Costs** A build mixing test frameworks, or testing Scala.js modules in a JS environment other than `NodeJs` or `JsDom`, cannot use a bare `__.test` and must narrow its module selectors.

**Settled by**

- [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).
- [Which JS environments does the epic cover on Scala.js?](https://github.com/jamesgorman2/scalatest/issues/39).

---

## `scalatest/test` runs every selected test module by default.

**Alternatives**

- Failing fast unless `--keep-going` is given, as Mill does, suits a build; but modules run unordered and in parallel, so which modules report depends on timing.
- Showing only the runs that started, as Mill does, hides that modules were skipped.

**Reasoning** A test report's coverage should not vary with scheduling (`../SPECIFICATION.md` R-056a).

**Costs** The default differs from Mill's: `--keep-going` no longer decides which selected modules run. Unless the user opts into `--halt-on-failure`, a failing build takes as long as a passing one.

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## Under `--halt-on-failure`, once any check, module or run reports a failure, `scalatest/test` starts no further module's tests, test worker or queued test class, and waits for what is running.

**Alternatives**

- Always running every module, without an opt-in, loses fast feedback on a large build.
- Stopping only further modules once a module's task has failed, as Mill's fail-fast does, lets a long module that fails early run to its end, and stops nothing where the other modules have already started.
- Stopping every running test class once one has failed ends sooner, but leaves classes in which nothing failed with only part of their results.

**Reasoning** The user trades coverage for speed, so once `scalatest/test` knows of a failure, no module's tests or test class that it has yet to start is worth starting (`../SPECIFICATION.md` R-185). A test class that is already running and has not failed gives its whole result only if it finishes (R-190, R-192).

**Costs** Which modules and test classes report depends on timing again, because modules run unordered and in parallel, and a queued test class or another module's compile may still start just after the failure. In a module that sets `testBatchFrameworkTasks`, a worker that has had no failure still runs every test class it was given.

**Settled by**

- [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).
- [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## Each selected test module's tests start once that module compiles, without waiting for other selected modules to compile.

**Alternatives** Compiling every selected module before any test starts gives an all-or-nothing start, but delays the first test until the slowest compile finishes.

**Reasoning** Mill's test task starts each module's tests on its own compile, so waiting for every compile would make `scalatest/test` slower than the task it replaces (`../SPECIFICATION.md` R-056b).

**Costs** A failing compile no longer stops every test before it starts: other modules' tests may already be running, and `--halt-on-failure` lets the ones in which nothing has failed go on (R-190, R-192).

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## A selected test module whose tests cannot start counts as a failure of `scalatest/test`.

**Alternatives**

- Leaving such a module to Mill's own console error omits the module from the report (`../SPECIFICATION.md` R-098e).
- Showing such a module without failing `scalatest/test` lets a build whose tests never ran look green.

**Reasoning** Where a module's own failure, such as a failed compile, keeps its tests from starting, the gap in coverage is unexpected, so `scalatest/test` fails (R-046c, R-137) and the consolidated output shows both that the module did not run and why (R-098e). Counting the module as a failure makes `--halt-on-failure` stop on it as on any other failure (R-185).

**Costs** One module that fails to compile fails `scalatest/test`, and under `--halt-on-failure` it also keeps other modules' waiting tests from starting.

**Settled by**

- [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).
- [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## Only `scalatest/test` produces consolidated output, leaving Mill's test tasks unchanged.

**Alternatives**

- A trait overriding each module's test tasks keeps `mill __.test` working, but each task consolidates only its own module's runs, leaving modules interleaved, and IDE and BSP launches reach the replacement (`../SPECIFICATION.md` R-003).
- Offering both the trait and the command doubles the surface, while only the command consolidates across modules.

**Reasoning** Of the Mill mechanisms examined, only an exclusive command that takes the `Evaluator` has a start, an end and the failure path (`../research/mill-command-lifetime.md` § 2, § 3). Confining the plugin's replacement of a module's test task to that command keeps `../SPECIFICATION.md` R-003 and R-060 without the replacement having to stand aside for other launches.

**Costs** Users run a command other than `mill __.test`, built on evaluator commands that Mill documents as experimental, and `scalatest/test` does not give consolidated output when an earlier goal on the command line fails without `--keep-going` (`../SPECIFICATION.md` R-062). `+` cannot join module selectors, one set of test arguments applies to every module (R-055), and nothing covers `testLocal` or `testCached`.

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## A test module's definition does not need to change for `scalatest/test` to run it.

**Alternatives** A plugin trait mixed into each test module, exposing the protected `testTask` and `aheadOfTimeDiscoveredTestClassesIfNeeded`, needs every module definition changed; a selected module without it would be neither run, as `../SPECIFICATION.md` § Scope requires, nor failed by R-167.

**Reasoning** `../SPECIFICATION.md` § Scope and the entry "Only `scalatest/test` produces consolidated output…" have `scalatest/test` run any test module its selectors name, so the plugin must reach each module's tests from outside it (R-092). Without a trait, evaluating the module's public `testForked` or `testOnly` with the plugin's own `TaskCtx` did so on every runtime, and driving Mill's test queue from the plugin did so on the JVM. Both kept each run's output off the console, gave it to the plugin (R-040, R-097a), and matched Mill's own task (R-053a, R-053b). Driving the test queue also held R-044 (`capture-and-console.md` "`../SPECIFICATION.md` R-040, R-097a and R-044 hold on every runtime, though meeting them needs Mill API that Mill does not keep stable.").

**Costs** On Scala.js and Native the plugin relies on Mill's own test body running correctly under a `TaskCtx` it did not build, and on the JVM it drives Mill's test queue itself (`architecture-running-tests.md` "The plugin runs a module's test discovery itself…"). A Mill change can break either route at run time, not compile time.

**Settled by**

- [Can the test command run a module's tests without the module mixing in a plugin trait?](https://github.com/jamesgorman2/scalatest/issues/45).
- [Can the test command hold R-044 on the JVM when the module mixes in no plugin trait?](https://github.com/jamesgorman2/scalatest/issues/48).

**See**

- `../research/mill-test-without-module-trait.md` § 3.4, § 4, § 6.
- `../research/mill-runner-progress-without-trait.md` § 3–5, § 7.

---

## On Scala.js, the epic covers the `NodeJs` and `JsDom` JS environments only.

**Alternatives**

- `NodeJs` alone leaves jsdom, the usual host for testing Scala.js DOM code, without consolidated output.
- Adding the browsers that `Selenium` and `Playwright` drive would need R-011, R-097a and R-043 relaxed, because those JS environments capture only part of the page's console output and drop what it buffered at close.
- `ExoegoJsDomNodeJs` works only with jsdom before version 27, which `JsDom` has moved past.
- `Phantom` works only if the module adds Jetty itself, and PhantomJS is no longer maintained.

**Reasoning** `JsDom` runs the page in a Node process, and a run's test event log and its captured stdout and stderr there all come from the launcher's files, so every requirement holds on it unchanged (`../SPECIFICATION.md` § Scope).

**Costs** Test code in a `JsDom` window does not have `require`, so a run's event log there shares the VM's stdout with test output and depends on framing (`architecture-test-event-log.md` "Under `JsDom`, a run's test event log is framed lines…"). Modules tested in any other JS environment, browsers included, do not get consolidated output.

**Settled by** [Which JS environments does the epic cover on Scala.js?](https://github.com/jamesgorman2/scalatest/issues/39).

**See**

- `../research/js-environment-channels.md` § 2, § 3.1, § 4.
- `../research/jsdom-channel.md` § 1.
- `../research/js-stdout-launcher.md`.

---

## On an unsupported Mill release, `scalatest/test` warns on the console and in every file output that is not only terse progress, and its behaviour beyond the warning is undefined (`../SPECIFICATION.md` R-157, R-158).

**Alternatives**

- Failing before any test starts on every unsupported Mill release, as `../SPECIFICATION.md` R-167 does for an unsupported test module, blocks every Mill upgrade until a release of the fork lists the new one.
- Failing whenever Mill loads a build that uses the plugin on an unsupported Mill release stops every `mill` command of that build, Mill's own test tasks and IDE and BSP import included, until a release of the fork lists that Mill release.
- A runtime check for the Mill internals `scalatest/test` needs cannot show that R-044 and R-089 hold, since a Mill change can break them without a runtime failure.
- Writing the warning at the start of terse progress puts text in the file that is not the character of a result, which `../SPECIFICATION.md` R-198 rules out.

**Reasoning** The warning tells a reader of the output that its guarantees do not hold there. No other requirement can be guaranteed there, since any of them may fail silently or loudly when a Mill internal it depends on changes, and integration tests have not run on that release.

**Costs** On an unsupported Mill release `scalatest/test` guarantees only the warning, and a reader who has only a file of terse progress does not see it. Below the release the plugin is built against, a failure is whatever the JVM throws, possibly a linkage error as the meta-build loads.

**Settled by**

- [Which Mill releases does the Mill plugin support, and what does the test command do on any other?](https://github.com/jamesgorman2/scalatest/issues/49).
- per conversation, for terse progress

**See** `../research/mill-command-lifetime.md` § 7.

---

## A release of the Mill plugin supports exactly the Mill releases its integration tests passed on, not a range.

**Alternatives**

- A range such as `1.1.x` promises Mill releases no integration test ran on.
- Supporting every Mill 1.x release from the one the plugin is built against onward relies on Mill's backward binary compatibility, which covers only its stable API, not the API `../SPECIFICATION.md` R-044 and R-089 rest on.

**Reasoning** A Mill change can break R-044 and R-089 without a compile error or a runtime failure, so only an integration test on a Mill release shows that they hold there.

**Costs** Supporting each new Mill release costs a CI run and a release of the fork, even when no code changes.

**Settled by** [Which Mill releases does the Mill plugin support, and what does the test command do on any other?](https://github.com/jamesgorman2/scalatest/issues/49).

**See** `../research/mill-command-lifetime.md` § 7.

---

## A test module's `testArgsDefault` arguments outside `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-s`, `-F`, `-T`, `-t`, `-z`, `-S` and `-W` are suppressed (`../SPECIFICATION.md` R-161).

**Alternatives**

- Passing the module's own arguments as Mill's task does lets a reporter the module configures print in each run, repeating the events as text in the consolidated output.
- Withholding only `-o` and `-e` keeps reporters off the console, but still passes the module's other reporters, which write output of their own, and its JUnit and TestNG arguments.
- A deny-list of every reporter, JUnit and TestNG argument still passes the arguments ScalaTest's `Framework` rejects (`-R`, `-i`, `-q`, `-Q`, `-A`); the user named the arguments a run keeps instead.
- Letting a module's own `-o` format the consolidated output formats one module apart from the rest, which is meaningless in output that consolidates every module.

**Reasoning** Under `scalatest/test` all console output goes through the plugin, so a reporter in a run only repeats what the event log already carries (`../SPECIFICATION.md` R-040, R-125a).

**Costs** Every argument `Framework` honours that the list does not name is withheld, so a module that configures an output of its own, such as a JUnit XML or HTML report (`-u`, `-h`) or a file of failed and canceled tests (`-M`), gets none under `scalatest/test`. The plugin must withhold each argument with its values by ScalaTest's own argument arities, since a flag that takes a value consumes the next argument whatever it is.

**Settled by** [Which ScalaTest 3.2.19 text configuration does the human-readable writer reproduce?](https://github.com/jamesgorman2/scalatest/issues/55).

---

## A canceled test fails `scalatest/test`, even where Mill's test task passes it.

**Alternatives** Passing a canceled test, as ScalaTest 3.2.20 does under sbt and Mill's test task, keeps existing builds green, but lets a build whose tests did not run for want of a precondition look green.

**Reasoning** A test is canceled where a precondition it needs is not met, so it did not test what it was written to test. If a canceled test did not fail `scalatest/test`, it would be an error a build could ignore, and no error should be ignorable (`../SPECIFICATION.md` R-046c, R-137).

**Costs** A build with a canceled test passes under Mill's test task and ScalaTest 3.2.20 and fails under `scalatest/test`.

**Settled by** [How does the test command learn whether a run reported a failure, and whether its stream ended without a runEnded event?](https://github.com/jamesgorman2/scalatest/issues/103).

---

## A node fails where any of its children fails, though no node's outcome is rolled up from its children (`../SPECIFICATION.md` R-046c).

**Alternatives**

- Failing only on a node's own state leaves a suite, run or module not failed when a test below it failed, so the result of `scalatest/test`, `--halt-on-failure` and the modules the failure of `scalatest/test` names would each have to walk the tree itself.
- Rolling failure into the outcome gives a node an outcome that no event carries, against R-098a–R-098e.

**Reasoning** The result of `scalatest/test`, `--halt-on-failure` and the modules the failure of `scalatest/test` names all ask whether anything at or below a node failed (R-137, R-185). One rule that passes failure up the tree answers all three. The JSON output, and the human-readable output where it prints in colour, show the rule's answer (R-148, R-149), so a reader does not walk the tree either.

**Costs** Each node carries two facts that a reader can confuse: a suite that completed has no outcome and can still have failed.

**Settled by** [When does a node fail?](https://github.com/jamesgorman2/scalatest/issues/358).

---

## In a build that uses the Mill plugin, `../SPECIFICATION.md` R-003 and R-060 hold only on supported Mill releases.

**Alternatives**

- Holding R-003 and R-060 on every Mill release the plugin runs on, in every build, fails in a build that defines a `ConsolidatedTest` module on any Mill release that changes evaluator commands.
- Holding R-003 and R-060 on every Mill release the plugin runs on, for a build that defines no `ConsolidatedTest` module, is unprovable on a release no integration test ran on, and a guarantee on an unsupported Mill release is not worth making.

**Reasoning** Integration tests show that R-003 and R-060 hold on each supported Mill release. No integration test runs on any other release.

**Costs** A build that uses the plugin on an unsupported Mill release, even one that defines no `ConsolidatedTest` module, has no guarantee that Mill's own test tasks and IDE launches behave as they do without the plugin.

**Settled by** [Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432).

---

## A selected module that gives no test result fails, unless `scalatest/test` was given an argument that filters which tests run.

**Alternatives**

- Failing each module that gives no test result whatever arguments `scalatest/test` was given, as Mill's `testOnly` fails a module where its selectors match nothing, makes `__.test` with `-s` unusable, since most of the modules it selects do not have the class.
- Passing each module that gives no test result, as Mill's `testForked` does, hides a module that has no test class, or whose own `testArgsDefault` match none of its tests.
- Treating a module's own `testArgsDefault` as a reason not to fail the module hides arguments in it that match nothing.
- Running one worker on an empty queue for a module with no test class to run, as Mill's `testForked` does, starts a JVM that cannot give a test result.
- Compiling every selected module and discovering its test classes before any module's tests run reports suite matchers that match nothing earlier, but delays every module's tests until the slowest compile finishes, against `../SPECIFICATION.md` R-056b.

**Reasoning** A module that gives no test result on its own terms is misconfigured, and passing it hides that (R-178). A module that the command's own arguments leave without a test is an expected result of selecting many modules, so it does not fail (R-098e). Arguments that leave every selected module without a test are almost certainly a mistake, so `scalatest/test` fails (R-175).

**Costs**

- A module with no tests passes under Mill's `testForked` and fails under `scalatest/test`.
- Where a filter argument is given, `scalatest/test` does not report a module that would give no test result without the argument either.
- Where one of several suite matchers matches nothing, such as a mistyped one, `scalatest/test` does not report it as long as a selected module gives a test result.
- `scalatest/test` learns that no tests matched in any selected module only once every selected module has ended.

**Settled by** per conversation

---

## A `-t` or `-z` that follows a `-s` applies to the suite of that `-s` only (`../SPECIFICATION.md` R-179).

**Alternatives**

- Applying every `-t` and `-z` to every suite that runs skips tests that the user asked for, without reporting it: `-s A -t x -s B` then runs only the test `x` of each suite, not every test of `B`. It also differs from ScalaTest's own `Runner`.
- Failing `scalatest/test` with an error on each combination whose meaning is ambiguous, such as a `-t` between two `-s`, makes valid ScalaTest arguments unusable.

**Reasoning** The order of the arguments says which suite the user means a test name for, and ScalaTest's `Runner` reads it that way. A user who knows ScalaTest's arguments therefore gets the tests they expect, and no test that they asked for is skipped.

**Costs**

- ScalaTest's `Framework`, which runs the tests under Mill, rejects `-s`. The fork's JVM `Framework` therefore accepts an argument of its own, `--suite-test`, by which the plugin gives a test worker the test matchers of one suite (`../ARCHITECTURE-APIS.md` § The emitter and the Mill plugin).
- The order of the arguments changes which tests run: `-t x -s A -s B` runs the test `x` of both suites, and `-s A -t x -s B` runs the test `x` of `A` and every test of `B`.

**Settled by** per conversation

---

## What does not run because of `--halt-on-failure`, from a module to a single test, is *not run*, and is not a failure.

**Alternatives**

- Reporting what was not started as failed names modules in which nothing failed.
- Reporting it as aborted, which is how a registered test that its own suite skipped is reported, gives an expected result and an unexpected one the same form.

**Reasoning** The user asked for this work not to start, so its absence is expected, and the consolidated output shows that absence without counting it as a failure (`../SPECIFICATION.md` R-186). The failure for which `scalatest/test` halted already fails it (R-137).

**Costs** A reader that looks only at which nodes failed does not see that coverage is incomplete. Where a fatal error makes Mill's evaluation of the modules throw, each module that Mill never started is still given a failure, even where the module did not start because `scalatest/test` had halted, because such an error behaves as it does without `--halt-on-failure`.

**Settled by**

- [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).
- Per conversation, for the tests that a failed test class did not start.

---

## Under `--halt-on-failure`, `scalatest/test` finishes every check before it halts for one that failed.

**Alternatives** Stopping the remaining checks at the first failure ends `scalatest/test` sooner, but hides each later check that would fail, and each later module that `scalatest/test` cannot run, until the user runs it again.

**Reasoning** The checks are fast, so there is no need to look for a failure after each one. No test starts until every check has ended (`../SPECIFICATION.md` R-193), so the user sees every failed check and every module that `scalatest/test` cannot run at once, before any time is spent on tests.

**Costs** After a check has failed, `scalatest/test` goes on for as long as the remaining checks take, which is longer where a module's dependency metadata has yet to be downloaded.

**Settled by** per conversation

---

## Under `--halt-on-failure`, a run stops after its first failure.

**Alternatives**

- Letting the failed test class run to its end shows all its failures, but a long class that fails early delays the result.
- Letting a test worker run the rest of its test classes after one has failed starts tests after a failure is known.
- Stopping a run at the moment its test event log ends can keep a suite whose structure cannot be read from aborting with the exception that the build tool must be told.

**Reasoning** A test class that has failed has already given the answer the user waits for, so neither its remaining tests nor its worker's remaining test classes are worth starting (`../SPECIFICATION.md` R-191). A run whose test event log has ended before the run is always aborted (R-102), so it has failed too, and no result of a later test class could be shown. Such a run finishes the test class that it is on.

**Costs** A test class with several failing tests may show only the first of them.

**Settled by** per conversation

---

## Under `--halt-on-failure`, a test class that a run passes over because of a failure is *not run* with reason *could not start*, not *halt on failure*, where no event read from the run's test event log says that the run passed over it.

**Alternatives**

- Giving such a class the reason *halt on failure* needs a record that the run passed over it, and the library does not have one. The run cannot write one after its test event log has ended, and the library does not read one that follows a line that it cannot decode.
- Leaving such a class out of the output leaves only the aborted run to tell the reader that test classes are missing, and the test worker can pass over many such classes before `scalatest/test` halts.

**Reasoning** A run records how it ended only after it has passed over every such class, so no event read from the log says how the run ended, and the run is aborted (`../SPECIFICATION.md` R-102). Such a class is therefore shown in the same way as any other test class that no event read from the log reports and that the worker's result for Mill does not name (`run-that-does-not-finish.md` "Where a run's test event log is lost…").

**Costs** The reason does not tell the reader that the run passed over the class because of `--halt-on-failure`.

**Settled by** [Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491).

---
