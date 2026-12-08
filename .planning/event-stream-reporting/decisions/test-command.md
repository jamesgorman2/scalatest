# Decisions: the test command and running modules

Decisions behind `../SPECIFICATION.md` on which modules, JS environments and Mill releases the test command runs on, how it runs them and with which of a module's own arguments, how a test command shortcut runs it, and when it fails, oldest first.

## Under the test command, each selected module's tests run as Mill's `testOnly` or `testForked` would run them.

**Alternatives** Holding only which tests run and their results, and leaving their processes to each feature, is cheaper to build but breaks a build whose tests rely on Mill's fork grouping, parallelism or sandbox working directory.

**Reasoning** A user who runs the test command in place of Mill's test task expects the same tests to run in the same processes, working directory and environment (`../SPECIFICATION.md` R-053a, R-053b).

**Costs** The plugin must take each run's output from the processes Mill's fork grouping and parallelism start, in Mill's sandbox working directory, rather than from processes it chooses because their output is easier to take, such as one worker for every module.

**Settled by** [May the Mill plugin run a module's tests in place of Mill's test task?](https://github.com/jamesgorman2/scalatest/issues/38).

---

## A run that did not complete fails the test command, even where Mill's test task passes it.

**Alternatives** Passing or failing such a run as Mill's test task does keeps the two results alike, but lets a build whose tests never finished look green.

**Reasoning** A run that did not complete leaves tests unrun, a gap in coverage whatever ended it (`../SPECIFICATION.md` R-046c, R-137).

**Costs** A build whose Native test binary crashes passes under Mill's test task and fails under the test command (`../research/native-stdio-wrapper.md` § 4).

**Settled by** [May the Mill plugin run a module's tests in place of Mill's test task?](https://github.com/jamesgorman2/scalatest/issues/38).

---

## A selected test module that does not test with the release of this fork whose test event logs the Mill plugin reads, or runs on Scala.js in a JS environment the epic does not cover, fails the test command before any test starts.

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

## The test command runs every selected test module by default.

**Alternatives**

- Failing fast unless `--keep-going` is given, as Mill does, suits a build; but modules run unordered and in parallel, so which modules report depends on timing.
- Showing only the runs that started, as Mill does, hides that modules were skipped.

**Reasoning** A test report's coverage should not vary with scheduling (`../SPECIFICATION.md` R-056a).

**Costs** The default differs from Mill's: `--keep-going` no longer decides which selected modules run. Unless the user opts into `--halt-on-failure`, a failing build takes as long as a passing one.

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## `--halt-on-failure` stops the test command starting any further selected module's tests once it has failed.

**Alternatives** Always running every module, without an opt-in, loses fast feedback on a large build.

**Reasoning** Where the user trades coverage for speed, the output still shows which modules did not run.

**Costs** Under `--halt-on-failure`, which modules report depends on timing again, as under Mill's fail-fast, because modules run unordered and in parallel.

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## Each selected test module's tests start once that module compiles, without waiting for other selected modules to compile.

**Alternatives** Compiling every selected module before any test starts gives an all-or-nothing start, but delays the first test until the slowest compile finishes.

**Reasoning** Mill's test task starts each module's tests on its own compile, so waiting for every compile would make the test command slower than the task it replaces (`../SPECIFICATION.md` R-056b).

**Costs** A failing compile no longer stops every test before it starts: other modules' tests may already be running, and `--halt-on-failure` stops only those not yet started (R-055).

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## A selected test module whose tests cannot start counts as a failure of the test command.

**Alternatives**

- Leaving such a module to Mill's own console error omits the module from the report (`../SPECIFICATION.md` R-098e).
- Showing such a module without failing the test command lets a build whose tests never ran look green.

**Reasoning** A module that did not run is a gap in coverage whatever stopped it, so the test command fails (R-046c, R-137) and the consolidated output shows both that it did not run and why (R-098e). Counting it as a failure makes `--halt-on-failure` stop on it as on any other (R-055).

**Costs** One module that fails to compile fails the whole test command, and under `--halt-on-failure` it also skips the modules not yet started.

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## Only an explicit test command produces consolidated output, leaving Mill's test tasks unchanged.

**Alternatives**

- A trait overriding each module's test tasks keeps `mill __.test` working, but each task consolidates only its own module's runs, leaving modules interleaved, and IDE and BSP launches reach the replacement (`../SPECIFICATION.md` R-003).
- Offering both the trait and the command doubles the surface, while only the command consolidates across modules.

**Reasoning** Of the Mill mechanisms examined, only an exclusive command that takes the `Evaluator` has a start, an end and the failure path (`../research/mill-command-lifetime.md` § 2, § 3). Confining the plugin's replacement of a module's test task to that command keeps `../SPECIFICATION.md` R-003 and R-060 without the replacement having to stand aside for other launches.

**Costs** Users run a command other than `mill __.test`, built on evaluator commands that Mill documents as experimental, and the test command does not give consolidated output when an earlier goal on the command line fails without `--keep-going` (`../SPECIFICATION.md` R-062). `+` cannot join module selectors, one set of class globs and framework arguments applies to every module (R-055), and nothing covers `testLocal` or `testCached`.

**Settled by** [Which runs does one set of consolidated output cover, and how does the user start it?](https://github.com/jamesgorman2/scalatest/issues/35).

---

## A test module's definition does not need to change for the test command to run it.

**Alternatives** A plugin trait mixed into each test module, exposing the protected `testTask` and `aheadOfTimeDiscoveredTestClassesIfNeeded`, needs every module definition changed; a selected module without it would be neither run, as `../SPECIFICATION.md` § Scope requires, nor failed by R-167.

**Reasoning** `../SPECIFICATION.md` § Scope and the entry "Only an explicit test command produces consolidated output…" have the test command run any test module its selectors name, so the plugin must reach each module's tests from outside it (R-092). Without a trait, evaluating the module's public `testForked` or `testOnly` with the plugin's own `TaskCtx` did so on every runtime, and driving Mill's test queue from the plugin did so on the JVM. Both kept each run's output off the console, gave it to the plugin (R-040, R-097a), and matched Mill's own task (R-053a, R-053b). Driving the test queue also held R-044 (`capture-and-console.md` "`../SPECIFICATION.md` R-040, R-097a and R-044 hold on every runtime, though meeting them needs Mill API that Mill does not keep stable.").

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

## On an unsupported Mill release, the test command warns on the console and in every file output, and its behaviour beyond the warning is undefined (`../SPECIFICATION.md` R-157, R-158).

**Alternatives**

- Failing before any test starts on every unsupported Mill release, as `../SPECIFICATION.md` R-167 does for an unsupported test module, blocks every Mill upgrade until a release of the fork lists the new one.
- Failing the meta-build also breaks Mill's own test tasks and IDE and BSP import in every build that uses the plugin, even one that defines no test command shortcut, until a release of the fork lists the new Mill release.
- A runtime check for the Mill internals the test command needs cannot show that R-044 and R-089 hold, since a Mill change can break them without a runtime failure.

**Reasoning** The warning tells every reader of the output that its guarantees do not hold there. No other requirement can be guaranteed there, since any of them may fail silently or loudly when a Mill internal it depends on changes, and integration tests have not run on that release.

**Costs** On an unsupported Mill release the test command guarantees only the warning. Below the release the plugin is built against, a failure is whatever the JVM throws, possibly a linkage error as the meta-build loads.

**Settled by** [Which Mill releases does the Mill plugin support, and what does the test command do on any other?](https://github.com/jamesgorman2/scalatest/issues/49).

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

## A test module's `testArgsDefault` arguments outside `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` and `-W` are suppressed (`../SPECIFICATION.md` R-161).

**Alternatives**

- Passing the module's own arguments as Mill's task does lets a reporter the module configures print in each run, repeating the events as text in the consolidated output.
- Withholding only `-o` and `-e` keeps reporters off the console, but still passes the module's other reporters, which write output of their own, and its JUnit and TestNG arguments.
- A deny-list of every reporter, JUnit and TestNG argument still passes the arguments ScalaTest's `Framework` rejects (`-R`, `-s`, `-i`, `-q`, `-Q`, `-A`); the user named the arguments a run keeps instead.
- Letting a module's own `-o` format the consolidated output formats one module apart from the rest, which is meaningless in output that consolidates every module.

**Reasoning** Under the test command all console output goes through the plugin, so a reporter in a run only repeats what the event log already carries (`../SPECIFICATION.md` R-040, R-125a).

**Costs** Every argument `Framework` honours that the list does not name is withheld, so a module that configures an output of its own, such as a JUnit XML or HTML report (`-u`, `-h`) or a file of failed and canceled tests (`-M`), gets none under the test command. The plugin must withhold each argument with its values by ScalaTest's own argument arities, since a flag that takes a value consumes the next argument whatever it is.

**Settled by** [Which ScalaTest 3.2.19 text configuration does the human-readable writer reproduce?](https://github.com/jamesgorman2/scalatest/issues/55).

---

## A canceled test fails the test command, even where Mill's test task passes it.

**Alternatives** Passing a canceled test, as ScalaTest 3.2.20 does under sbt and Mill's test task, keeps existing builds green, but lets a build whose tests did not run for want of a precondition look green.

**Reasoning** A test is canceled where a precondition it needs is not met, so it did not test what it was written to test. If a canceled test did not fail the test command, it would be an error a build could ignore, and no error should be ignorable (`../SPECIFICATION.md` R-046c, R-137).

**Costs** A build with a canceled test passes under Mill's test task and ScalaTest 3.2.20 and fails under the test command.

**Settled by** [How does the test command learn whether a run reported a failure, and whether its stream ended without a runEnded event?](https://github.com/jamesgorman2/scalatest/issues/103).

---

## A node fails where any of its children fails, though no node's outcome is rolled up from its children (`../SPECIFICATION.md` R-046c).

**Alternatives**

- Failing only on a node's own state leaves a suite, run or module not failed when a test below it failed, so the test command's result, `--halt-on-failure` and the modules the test command's failure names would each have to walk the tree itself.
- Rolling failure into the outcome gives a node an outcome that no event carries, against R-098a–R-098e.

**Reasoning** The test command's result, `--halt-on-failure` and the modules the test command's failure names all ask whether anything at or below a node failed (R-137, R-055). One rule that passes failure up the tree answers all three. The JSON output, and the human-readable output where it prints in colour, show the rule's answer (R-148, R-149), so a reader does not walk the tree either.

**Costs** Each node carries two facts that a reader can confuse: a suite that completed has no outcome and can still have failed.

**Settled by** [When does a node fail?](https://github.com/jamesgorman2/scalatest/issues/358).

---

## A test command shortcut runs the test command through an evaluator command that Mill loads with the build.

**Alternatives**

- A command that is not exclusive gets an `Evaluator` that fails at the test command's first use of it.
- A command of the root module, named for the group of tests, is a command, not the module that `../SPECIFICATION.md` R-126 requires.
- An `ExternalModule` alias serves one fixed set of arguments that the plugin defines, not the build.

**Reasoning** Where a `mill` command names only a module, Mill runs a task only through the module's default task, so the command that runs the test command must be a command of the test command shortcut, which is a module of the build. The test command needs Mill's `Evaluator`, which Mill gives only to an exclusive command.

**Costs** Mill documents evaluator commands as experimental, and its compatibility policy does not cover them. A Mill release that changes evaluator commands can therefore make every `mill` command of a build that defines a test command shortcut fail, including Mill's own test tasks and IDE and BSP import, so `../SPECIFICATION.md` R-003 and R-060 hold only on supported Mill releases.

**Settled by**

- [Can a build's module make mill <module> alone run the test command?](https://github.com/jamesgorman2/scalatest/issues/433).
- [Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432).

**See**

- `../research/mill-module-default-command.md` § 2.1, § 2.3, § 3.2 and § 4.
- `../research/mill-command-lifetime.md` § 7.

---
