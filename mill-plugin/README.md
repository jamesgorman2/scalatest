# ScalaTest's Mill plugin

The plugin `com.edc:scalatest-mill_mill1_3` adds the command `scalatest/test`. It runs the tests of one or more JVM test modules. While they run, it writes progress output, which gives how many suites and tests have ended, to the console and, on request, to files. Once every run has ended, it writes one consolidated output grouped by module and run: human-readable output on stdout and, on request, human-readable or JSON output in files. The consolidated output is a tree of nodes: the root contains a node for each module, which contains its runs, which contain their suites, scopes and tests. A module's node can also contain test classes that are not run (§ What did not finish or did not run). Grouping the output this way keeps test output readable, by people and by tools, on parallel and multi-module runs. A build can also define a `ConsolidatedTest` module, a module that runs `scalatest/test` with arguments the build sets (§ `ConsolidatedTest` modules).

The plugin, the fork's ScalaTest artifacts and the consolidation library are released together, as version `3.2.20`.

## Requirements

- Mill 1.3.1 only.
- Test modules built with Scala 3.3 or later. The fork is built with Scala 3.3.8, so a test module on Scala 2, 3.1 or 3.2 cannot use it.
- JVM test modules. `scalatest/test` fails if a selected test module is a Scala.js or Native module (§ Module selectors).
- Test modules that test with this fork's ScalaTest at the plugin's version, `3.2.20`. A module can depend on `com.edc::scalatest` or on the artifact of a single style, such as `com.edc::scalatest-flatspec`, directly or transitively. The version that counts is the one Mill resolves. `scalatest/test` fails if a selected module tests with MUnit, uTest, upstream `org.scalatest::scalatest` or another version of this fork (§ Module selectors).

## Installation

The fork and the plugin are published only to the local Ivy repository, `~/.ivy2/local`. At the root of this repository, publish the fork; then, in `mill-plugin/`, publish the plugin:

```
sbt scalatestCompatible/publishLocal scalacticDotty/publishLocal scalatestDotty/publishLocal
cd mill-plugin
./mill --no-daemon plugin.publishLocal
```

On Windows, run `sbt.bat` and `mill.bat`. [CONTRIBUTING.md](CONTRIBUTING.md) § Publishing gives the steps in full.

## Adding the plugin to a build

Add `"com.edc::scalatest-mill::3.2.20"` to the `mvnDeps` in the header of `build.mill`, and give each test module the fork's `scalatest` (§ Requirements). For example:

```scala
//| mvnDeps: ["com.edc::scalatest-mill::3.2.20"]
package build

import mill.*
import mill.scalalib.*

object core extends ScalaModule {
  def scalaVersion = "3.3.8"

  object test extends ScalaTests, TestModule.ScalaTest {
    def mvnDeps = Seq(mvn"com.edc::scalatest::3.2.20")
  }
}
```

A build names the plugin only in the `build.mill` header and in its code for its `ConsolidatedTest` modules, such as a `ConsolidatedTest` module's definition or an argument value that a `ConsolidatedTest` module starts from (§ `ConsolidatedTest` modules). No test module's definition needs to name it, and Mill's own test tasks, such as `mill core.test`, behave as they do without it.

## Quick start

`mill scalatest/test core.test` runs the tests of `core.test` from the build above. While they run, the console shows how many have ended (§ Progress output). Once every run has ended, stdout shows the module's suites and tests, then a summary line. Without Mill's prefix on each line, this reads:

```
[core.test]
  AlphaSpec:
    - adds
  ZetaSpec:
    - subtracts
Suites: 2/2: 2 succeeded. Tests: 2/2: 2 succeeded
```

If Mill has just compiled the tests, the compile's output follows the suites (§ Captured output). On Windows, a suite can appear more than once (§ How each module runs).

The command fails if a test fails (§ Results and failures). To also write the JSON output to a file, add `-fJ reports/tests.json`.

## Running `scalatest/test`

```
mill scalatest/test <module selectors> [-o[<reporter><characters>]] [-f<reporter><characters> <path>]... [--halt-on-failure] [-- <test arguments>]
```

For example, `mill scalatest/test core.test util.test -fJ reports/tests.json -- -s samples.Alpha -n samples.Fast`.

Unless an error below says otherwise, each error in this section stops `scalatest/test` before any test starts. It then does not write progress, human-readable or JSON output, and leaves each `-f` file as it was.

### Module selectors

Give one or more module selectors before the `--`, as separate arguments. The module selectors, the output arguments and `--halt-on-failure` can be in any order. Do not join module selectors with `+`, because Mill reads `+` as the start of its next goal. A module selector, such as `__.test`, selects the test modules among the modules that it resolves to, so `__` selects every test module. A module that is selected more than once runs once.

Every selected module runs with the same test arguments (§ Test arguments). Without `--halt-on-failure` (§ Halting on failure), a module runs even if another module fails, with or without Mill's `--keep-going`. If a module has no test class to run, `scalatest/test` does not start a test worker for it. A module's tests start after the module has compiled and the dependencies of every selected module have resolved. They do not wait for other modules to compile.

Before any module's tests start, `scalatest/test` checks if it can run each selected module. It checks every module, even if an earlier check fails, and with or without `--halt-on-failure`.

- If a check finds that its module cannot run, `scalatest/test` reports an error and does not run any tests (**Errors**, below).
- If an error stops a check before it finds the answer, such as a dependency that does not resolve, the check fails. With `--halt-on-failure`, `scalatest/test` then does not start any module's tests. Without it, the tests of every other module still run.

**Errors.** If no module selector is given, `scalatest/test` fails before it deletes any file. Otherwise, it deletes any file at each `-f` path (§ Output files) and then checks the module selectors. It fails on each of these errors:

- A module selector resolves to no module, or to no test module. The failure names the module selector. Nothing is left at the path of any `-f`.
- A selected test module cannot run because:
  - it is a Scala.js or Native module;
  - it does not test with this fork's ScalaTest at the plugin's version (§ Requirements);
  - its `testArgsDefault` has an argument that ScalaTest does not recognise (§ The module's own ScalaTest arguments).

  The failure lists each such module under `selected test modules not run:`. Under `selected test modules cannot start:`, it also lists each other selected module whose tests are already known not to start, such as one whose dependencies fail to resolve, with the failure its module node would have.

  Progress output has already started by then. § Results and failures says how it ends, and what is left at the path of each `-f`.

### Output arguments

Give at most one `-o`, for stdout, and any number of `-f`, each followed by the path of its file (§ Output files). The *reporter*, straight after `-o` or `-f`, sets what the argument writes:

- `H` writes human-readable output.
- `J` writes JSON output. Only an `-f` takes it.
- `P` writes progress output while the tests run (§ Progress output).
- `H` and `P` together, in either order, write progress output and then human-readable output.

If no `-o` is given, the console gets progress output and then human-readable output, as with `-oHP`. An `-o` alone, with no reporter or characters, writes nothing to stdout. It needs an `-f` beside it. The tests still run and decide the result.

The characters after the reporter format or filter its output, as `w` and `c` do in `-fHwc <path>` (§ Formatting and filtering characters). They apply only to the output their own argument writes. Under `-oHc -fH tests.txt`, stdout omits succeeded tests and `tests.txt` keeps them. The order and repeats of the characters do not matter.

Human-readable output is written to stdout after every `-f` file.

**Errors.**

- An `-o` or `-f` that is not followed by a reporter it takes, such as `-oJ`, `-ow`, `-fw <path>` or `-fcwH <path>`. The failure names the argument.
- A character that the reporter before it does not take, such as the `z` of `-oHz`, the `t` of `-oPt`, the second `H` of `-fHH <path>` or the `H` of `-fJH <path>`. The failure names the character.
- A second `-o`.
- An `-o` alone, without an `-f`. The failure says that no output is specified.

### Output files

An `-f` writes human-readable or JSON output to the file at its path once every run has ended, whatever the tests' outcomes. An `-f` with `P` creates its file before any test starts and writes progress output to it while the tests run, so a person or a script can follow the file. A relative path resolves against the workspace root, the folder that contains `build.mill`, and missing parent folders are created.

Once the arguments are accepted, `scalatest/test` deletes any file already at each `-f` path, in argument order. It fails at the first path that is a folder, that has a file as a parent folder, or whose file it cannot delete (**Errors**, below). Files at later paths are then left as they were.

- `-fJ <path>` writes the JSON output (§ JSON output).
- `-fH <path>` writes what an `-oH` with the same characters writes to stdout, without Mill's line prefix, such as `1] `.
- `-fP <path>` writes a *progress file*, which contains counts lines (§ Progress output).
- `-fPt <path>` writes a *terse file*, which contains one character for each result (§ Formatting and filtering characters).
- `-fHP <path>` and `-fHPt <path>` write the same progress output, and then human-readable output to the same file.

In a file of human-readable or progress output, lines end with the platform's line separator, and colour is written as ANSI escape codes unless the argument has `w`.

**Errors.**

- An `-f` with no path, such as an `-fH` as the last argument or before an argument that starts with `-`. The failure says that `-f` must be followed by a path. To give a path that starts with `-`, put `./` before it, as in `-fJ ./-report.json`. On Windows, `.\` also works.
- An `-f` whose path is not valid, such as one containing a character the platform does not allow. The failure names the path and the reason.
- Two `-f` whose paths are the same once resolved and their `.` and `..` segments removed. The failure names the path.
- A folder, or a file that cannot be deleted, at an `-f` path. The failure names the path.
- An `-f` path with a parent folder that is a file, such as `reports/tests.txt` where `reports` is a file. The failure names the path and that file, which is left as it was.
- A file that cannot be created for an `-f` with `P`. The failure names the path. By then, `scalatest/test` has deleted the file at each `-f` path.
- A file that cannot be written whole, while the tests run or once every run has ended.
  - If progress output cannot be written to a file while the tests run, the tests go on, even with `--halt-on-failure`. Nothing more is written to that file.
  - Every other output is still written, and a partly written file is deleted.
  - An `-f` without `P` cannot write its file if something is put at the path after the arguments are accepted, such as by a test. What was put there is left as it was.
  - `scalatest/test` fails, naming what failed in the tests, if anything did (§ Results and failures), then each unwritten file on its own line.

### Formatting and filtering characters

Each reporter takes these characters:

| Reporter     | Formatting characters         | Filtering characters |
|--------------|-------------------------------|----------------------|
| `H`          | `w` and `d`                   | all                  |
| `P`          | `w` and, in an `-f`, `t`      | none                 |
| `H` with `P` | `w`, `d` and, in an `-f`, `t` | all                  |
| `J`          | none                          | all                  |

The formatting characters are:

- `w` turns off the plugin's colour. Escape codes that tests write are kept. Without `w`:
  - These are red: a failed node's line, its exception and stack trace, and the lines that show its outcome, outcome message and failures. The node's messages and captured output, and the summary line, keep their own colours.
  - These are orange, unless they are red because of a failure: the lines of everything that is *not run* with the reason *could not start* or *run stopped* (§ What did not finish or did not run). A terminal that does not support 256 colours may not show orange.
  - These are yellow, unless they are red because of a failure: the lines of ignored tests, of pending tests and scopes, of alerts, of captured stderr, and of everything that is *not run* with the reason *halt on failure*.
  - If a suite is not run but contains a nested suite that failed, the suite's name is red. The line that shows that the suite is not run stays orange or yellow.
  - A line that counts what did not run in a suite or scope, such as `(2 tests not run)`, has the colour of what it counts.
  - In a counts line (§ Counts line), and so in the summary line, the count of what succeeded is green, the counts of what failed or aborted are red, and the counts of canceled, ignored and pending tests are yellow. The rest of the line is cyan.
- `d` ends the line of each node that has a duration with the duration in parentheses, as ScalaTest's `-oD` does, such as `- pushes (12 milliseconds)`. Each node's `duration` in [JSON.md](JSON.md) says when the node has one. The line of an *incomplete* node (§ What did not finish or did not run) never shows a duration.
- `t` writes *terse progress* in place of counts lines: one character for each result, all on one line.

The characters of terse progress are:

| Character | Colour | Result                                                                    |
|-----------|--------|---------------------------------------------------------------------------|
| `.`       | green  | a test succeeded                                                          |
| `F`       | red    | a test failed                                                             |
| `C`       | yellow | a test was canceled                                                       |
| `I`       | yellow | a test was ignored                                                        |
| `P`       | yellow | a test is pending                                                         |
| `A`       | red    | a suite aborted, which includes an *incomplete* suite                     |
| `R`       | red    | a run aborted                                                             |
| `M`       | red    | a module has a failure attached to it, such as because it did not compile |

- A terse file gains each character soon after `scalatest/test` learns of the result.
- Nothing else has a character. Examples are a suite or module that failed only because of a failed test, a run that stopped, and anything that shows `*** NOT RUN ***`.
- If a test worker dies, each suite that was running in it has an `A` before the `R` of its run. For example, the file gains `AAR` if a suite and a suite nested in it were running.
- With `H`, the human-readable output starts on the line after the characters.

Each filtering character omits one kind of node or message from the human-readable or JSON output that its argument writes:

- `c` omits succeeded tests. If a test was executed more than once, it omits each execution that succeeded.
- `x` omits ignored tests, `e` pending tests, and `r` pending scopes.
- `o` omits info messages, and `m` markup messages.

For every filtering character:

- A node that a character omits is kept as a header if a node beneath it is kept, such as a pending scope containing a failed test under `r`, or a succeeded test that runs a suite under `c`.
- A scope is omitted, at any depth, if all its child scopes and tests are omitted. It is kept if it has failed or is not run. An empty scope is kept unless a character omits it.
- It never omits a module, run or suite. It also never omits anything that is not run (§ What did not finish or did not run).
- The messages of an omitted node, or of a node kept as a header, are omitted. Notes and alerts are omitted only with their node.
- It does not change progress output or the human-readable output's summary line, which still count every suite and test.

### Halting on failure

With `--halt-on-failure`, `scalatest/test` halts after it finds a failure. It does not start any more tests, except in the cases below, and it waits for what is already running. The argument does not take a value. It can be anywhere before the `--`, as in `mill scalatest/test __.test --halt-on-failure -- -n samples.Fast`. Giving it more than once has no further effect.

A failure is anything that makes a node of the consolidated output fail (§ Results and failures). Examples are a failed or canceled test, a test worker that dies, and a module that does not compile. `scalatest/test` does not wait for a module to end before it finds a failed test. It usually finds the failure as soon as the test fails.

After `scalatest/test` has halted, it does not start:

- the tests of a module whose tests have not started, even if the module is already compiling;
- any more test workers. A test worker is a JVM process in which Mill runs test classes;
- a test class that is waiting for a test worker. Very occasionally, a test worker still takes and runs one just after the failure.

If a test class fails, its test worker also does not start any more tests or test classes. A test class fails if one of its tests fails or is canceled, or if the class or a suite nested in it aborts.

These continue until they end:

- a task that is already running, such as a compile;
- the tests that are already running in a test worker whose test class failed;
- the whole of the test class that is running in any other test worker. If a module sets `testBatchFrameworkTasks`, each of its test workers receives all its test classes at once. A failure elsewhere then does not stop any of those test classes from running.

ScalaTest treats a suite of one of its path traits, `PathAnyFunSpec` or `PathAnyFreeSpec`, differently. The suite can be the test class itself, or be nested in it. ScalaTest runs all the tests of the suite early, before the test class starts. If the test class starts, the output therefore shows the result of each of these tests, even if one of them failed or a nested suite did not start. The output does not show a test that the ScalaTest arguments exclude, although ScalaTest runs that test too.

`scalatest/test` then writes its output and fails. The output shows most of what did not start as *not run*, with the reason *halt on failure*. § What did not finish or did not run gives the other cases.

A test worker records what happens in its run. It stops recording if:

- ScalaTest cannot read the structure of a test class, such as when the class's `nestedSuites` method throws;
- it cannot write something that the run reports.

With `--halt-on-failure`, a test worker that has stopped recording does not start any more test classes. If the test class that is running at that time has already failed, it does not start any more tests. If it has not, it continues to its end, even if one of its tests fails later.

### Test arguments

The arguments after the `--` are the *test arguments*. They are ScalaTest runner arguments that apply to every selected module. A module can also have ScalaTest arguments of its own, in its `testArgsDefault`. These are not test arguments, but are combined with them (§ The module's own ScalaTest arguments).

Each module runs in the same way as with `mill <module>.testForked <test arguments>`. The exceptions are:

- the suite matchers. `scalatest/test` applies these itself, because ScalaTest does not accept `-s` under Mill's own test tasks;
- the module's own arguments (§ The module's own ScalaTest arguments);
- a module that does not give a test result (below);
- a module that fails because no test worker took one of its test classes from Mill's test queue (§ How each module runs);
- the tests that do not start because of `--halt-on-failure` (§ Halting on failure).

The `-w`, `-m` and `-s` arguments are *suite matchers*: they match suites by package or class name. If any is given, only the test classes that one of them matches run. `-s` matches the class with that fully qualified name, `-m` the classes in a package, and `-w` the classes in a package and its sub-packages. Both `-m` and `-w` compare the start of the class's name, as ScalaTest does, so `-w samples.Al` also matches `samples.Alpha`.

The `-t` and `-z` arguments are *test matchers*: they match tests by name. `-t` matches the test with that name, and `-z` each test whose name contains that text. Where a test matcher stands among the arguments decides which suites it applies to:

- A test matcher before any `-s` applies to every suite that runs.
- A test matcher after a `-s` applies only to the suite of the latest `-s` before it. A `-w` or `-m` never has test matchers of its own.

For example, `-s samples.Alpha -t pushes -s samples.Beta` runs only the test `pushes` of `samples.Alpha`, and every test of `samples.Beta`.

If several arguments select tests of one suite, the suite runs each test that any of them selects:

- `-w samples -s samples.Alpha -t pushes` runs every test of `samples.Alpha`, because `-w samples` matches the whole suite.
- `-z adds -s samples.Alpha -t pushes` runs the tests of `samples.Alpha` whose names contain `adds`, and its test `pushes`.

Each selected module must give a test result: a report of a test as succeeded, failed, ignored, pending or canceled, or of a suite as aborted. This does not apply to a module that is not run, or that has a test class that is not run (§ What did not finish or did not run).

A *filter argument* is a `-w`, `-m`, `-s`, `-t`, `-z`, `-n` or `-l` that `scalatest/test` was given, on its command line or by a `ConsolidatedTest` module. An argument in the module's own `testArgsDefault` is not a filter argument. What happens to any other module that does not give a test result depends on the filter arguments:

- With a filter argument, the module does not fail, whether it had no test class to run or its test workers ran and reported no test. The human-readable output leaves the module out, with its runs and captured output. The JSON output gives it the outcome `noTestsMatched` ([JSON.md](JSON.md) § Module), with any runs it had.
- Without one, the module fails (§ How each module runs). Examples are a module with no test class, and one whose own `testArgsDefault` match none of its tests.

No test worker starts for a module that has no test class to run. A module that has failed for another reason, such as a test worker that died, keeps only that failure. `scalatest/test` does not report a suite matcher that matches nothing, as long as a selected module gives a test result.

`scalatest/test` accepts a test argument only in one of these forms:

- `-D` with a config map entry joined to it, such as `-Dcolour=blue`;
- `-P` with a thread count of 1 or more joined to it, such as `-P4`, or `-PC`, which sets no limit on the number of threads and takes no thread count;
- `-n`, `-l`, `-m`, `-w`, `-s`, `-F`, `-T`, `-t`, `-z`, `-S` or `-W`, followed by the values ScalaTest's runner takes with it, such as `-n samples.Fast`.

**Errors.**

- A test argument in none of the forms above, such as `-oD`, `foo`, a second `--`, `-n` with no value, `-W` without two integers, `-D` with an empty key or value, `-P0` or `-PC4`. The failure names the argument.
- One of the flags above, alone or with its value joined to it, before the `--`, or anywhere if no `--` is given. The failure names the argument.
- Filter arguments that leave every selected module without a test result. The failure names them, as in `scalatest/test: no tests matched -w samples -z adds in any selected module`. It comes once every selected module has ended, after `scalatest/test` has deleted each `-f` file. § Results and failures says how progress output ends, and what is left at the path of each `-f`. What `scalatest/test` captured, including its runs' output, goes to Mill's console. If a selected module fails, such as on its compile, or a failure is attached to the root, `scalatest/test` writes its output and fails for that instead (§ Results and failures).

### The module's own ScalaTest arguments

Only the flags in a module's `testArgsDefault` that § Test arguments accepts are used, with their values. Other flags, including reporter flags, are dropped.

The test arguments, whether given after the `--` or set by a `ConsolidatedTest` module, replace some of the module's own:

- If they include a suite matcher, all of the module's suite matchers are dropped, along with each test matcher that follows a `-s` of the module.
- If they include a test matcher, all of the module's test matchers are dropped, including those that follow a `-s` of the module.
- A `-D` entry replaces the module's entry with the same key. The module's other entries are kept.
- A `-l` is added to the module's own, so the tags of both are excluded.
- Any other flag replaces the module's arguments with that flag.

The module's suite matchers and test matchers that are not dropped apply as § Test arguments describes, so a test matcher that follows a `-s` still applies to that suite only. For example, if a module's `testArgsDefault` is `-s samples.Alpha -t pushes -s samples.Beta`:

- `-s samples.Beta` runs every test of `samples.Beta`, and nothing of `samples.Alpha`;
- `-t pops` runs the test `pops` of `samples.Alpha` and of `samples.Beta`.

**Errors.** A selected module's `testArgsDefault` has an argument ScalaTest's runner does not recognise. `scalatest/test` fails as for a module it cannot run (§ Module selectors). The failure names the module and each unrecognised argument.

## How each module runs

Each module's tests run in the test workers that Mill's `testForked` starts for each fork group with a test class to run. A module that does not set `testForkGrouping` has one fork group. No test worker starts for a module with no test class to run, though Mill's `testForked` runs one worker for it. Each test worker hosts at most one ScalaTest run. A module's runs are numbered from 1, by fork group, then by worker.

- A module that does not set `testBatchFrameworkTasks` runs through Mill's test queue. With `testParallelism` on (the default), Mill starts a fork group's first worker, then a further worker only if a test class remains in the group's queue, up to the lesser of Mill's `--jobs` and the number of the group's test classes to run. The group's workers run in parallel. On Windows, Mill sometimes gives one test class to more than one of these workers. The class then runs in each of them, and the output shows and counts its suite once for each run. With `testParallelism` off, each fork group gets one worker, and the workers run one after another.
- A module that sets `testBatchFrameworkTasks` gets one worker for each fork group, whatever its `testParallelism`. The worker is given the group's class list as `testForkGrouping` gives it, less, if suite matchers are given, the classes that none of them matches. The workers of different fork groups run in parallel.

Each worker gets the environment that a worker of Mill's own `testOnly` or `testForked` would get from the same `mill` command line. If the module's `propagateEnv` is on, that is the environment of the `mill` command line that runs `scalatest/test`, not that of a running Mill daemon, overlaid by the module's `allForkEnv`. By default, `allForkEnv` contains the module's `forkEnv` and the variables Mill adds, such as `MILL_WORKSPACE_ROOT`. If `propagateEnv` is off, it is the module's `allForkEnv` alone.

If a test worker dies, its run is aborted, unless it had already aborted or stopped ([JSON.md](JSON.md) § Run node). If the worker had no run, its module fails. The runs of other test workers keep their results. § What did not finish or did not run says how the output shows the tests and test classes that this affects.

**Errors.** In each case below, the module fails (§ Results and failures). Without `--halt-on-failure`, the other modules' tests still run. The failure is attached to the module's node, which is aborted ([JSON.md](JSON.md) § Module). If the failure comes from a test worker that had a run, it is attached to that run's node instead, unless the case says otherwise ([JSON.md](JSON.md) § Run node). § What did not finish or did not run says how the output shows the module's test classes that did not run.

- The module's dependencies fail to resolve, or a task that its tests depend on fails, such as its compile. The module's tests do not start. The failure contains the resolution's error, or names each failed task as Mill writes its name, with that task's error.
- Mill's test discovery for the module throws. The failure contains the error.
- A fork group's files cannot be written, or a test worker cannot be run, such as `Could not run worker 0 of fork group 1: <error>`.
- A test worker's process ended before its run started: `Worker 0 of fork group 1 ended before its run started`, followed by what the process wrote.
- A test worker's test event log cannot be read, or contains a line that cannot be decoded.
- Two of the module's fork groups would share a `processFolder`, as when each runs only the same test class or, on a case-insensitive filesystem, only classes whose names differ only in case. No test of the module runs.
- The module does not give a test result, and `scalatest/test` was not given a filter argument (§ Test arguments). The failure is `no tests returned`. If the module's `testArgsDefault` has filter arguments, the failure names them instead, such as `testArgsDefault -w samples.Gone returned no tests`. The module does not get this failure if it has failed for another reason, or has a test class that is not run (§ What did not finish or did not run).
- `scalatest/test` cannot read which test classes a test worker took from Mill's test queue, and so cannot find out what became of some of the module's test classes. The failure starts with `Could not find out which test classes did not run:`, followed by the names of those test classes. Below that, it gives the error for each such test worker, such as `Could not read the claim files of worker 0 of fork group 1: <error>`. It is attached to the module's node, even if the test worker had a run. The output does not show those test classes as not run.
- No test worker took one or more of the module's test classes from Mill's test queue. This failure is very rare, and happens if Mill cannot take a test class from the queue and ignores the error. Running the command again is likely to run those test classes, because Mill then writes a new queue. The failure is `These test classes did not run, because no test worker took them from Mill's test queue:`, followed by the names of those test classes. The module does not get this failure if it has failed for another reason, or if `scalatest/test` has halted (§ Halting on failure).

## Output

### Progress output

Progress output shows how far the tests have got. With `t`, it is terse progress (§ Formatting and filtering characters). Otherwise it starts with the message `Discovering Suites to run...`, once the module selectors have resolved. Once the test classes of at least one module are known, it gives the latest counts as a counts line (§ Counts line).

**On a console that can redraw**, counts lines are shown as one line that changes in place, the *progress line*. A console can redraw if Mill's ticker is on and Mill knows the width of the terminal. The progress line is part of Mill's prompt, below Mill's header and above its lines for tasks:

```
276/278+, 2+ left] mill scalatest/test __.test 6s
scalatest] 5s Suites: 0/4. Tests: 12/26+: 10 succeeded, 2 ignored
```

- Mill adds the time, such as `5s`, once the line is a second old. It is the time since the line was last added to the prompt, so it can restart once, when the checks end and the tests start.
- The line changes at most once every 100 milliseconds, so it can skip some counts.
- If the line is wider than the terminal, Mill removes text from its middle.
- If the terminal is too short for every line of the prompt, the progress line takes the place of a task's line. On a terminal of 8 rows or fewer, Mill does not show the progress line while it also has a task's line to show.
- On a terminal that reports a width of 0, Mill's prompt is empty, so the terminal does not show any progress until the last module ends.

**On any other console, and in a progress file**, each counts line is a new line. Examples of such a console are a CI log, output sent to a file or a pipe, and a terminal under Mill's `--ticker false`. On a console, the message and the counts lines go to stdout, as the human-readable output does. Without Mill's prefix on each line, they read:

```
Discovering Suites to run...
Suites: 0/4. Tests: 0/0+
Suites: 0/4. Tests: 22/26+: 20 succeeded, 2 ignored
Suites: 2/4: 2 succeeded. Tests: 46/54: 42 succeeded, 4 ignored
```

A line is added only if the counts have changed, and at most once every 10 seconds on a console or every second in a progress file. Neither the first counts line nor the one that ends progress output waits for that time to pass.

**When the last module ends**, the progress line is removed. With `H`, as by default, the human-readable output follows, and its summary line gives the final counts. Without `H`, the last counts line gives the final counts, and goes to stdout on a console. Terse progress has no counts line, so a file of an `-fPt` does not give the final counts.

If a module does not compile, Mill reports this only after the tests of every other module have ended. Until then, the expected numbers of suites and tests keep their `+` (§ Counts line), and a terse file does not have the module's `M`.

### Counts line

A counts line gives how many suites have ended, how many are expected, and how many of those that ended succeeded, failed or aborted. For example, `Suites: 3/4` means that 3 of the 4 expected suites have ended. It then gives the same for tests, which can succeed, fail, or be canceled, ignored or pending. This example shows every count that a counts line can contain:

```
Suites: 3/3: 1 succeeded, 1 failed, 1 aborted. Tests: 9/9: 5 succeeded, 1 failed, 1 canceled, 1 ignored, 1 pending
```

- A count of zero is left out, as in `Suites: 0/4. Tests: 0/0+`.
- A suite that has still to start, is still running or never ran counts only towards the expected number. Any other suite counts as:
  - aborted, if its outcome is aborted;
  - failed, if it has failed in any other way (§ Results and failures), such as because one of its tests failed or was canceled, or because a suite nested in it failed;
  - succeeded, otherwise.
- A nested suite is counted as well as the suite around it.
- A `+` after an expected number means that the number is probably incomplete:
  - The expected number of suites has a `+` until, for each selected module, either its test classes are known or it has ended.
  - The expected number of tests has a `+` while the number of suites has one, or while any suite has still to start.
- Either expected number can also grow without a `+`. A test class can contain nested suites, which are counted only once the class has started, and a running suite can add tests.
- A suite whose `run` method a test calls directly counts as still to start, even while it runs, so it can bring back the `+` of the tests until the suite around it ends. When the whole run ends, it counts as aborted, because it is *incomplete* (§ What did not finish or did not run).
- The counts can fall. For example, a module in which no test matched is counted until its test workers have ended, and is then left out.

### Human-readable output

If a filter argument was given, the output leaves out each module that does not give a test result, with its runs and captured output (§ Test arguments). It keeps the module if the module has failed, is not run, or has a test class that is not run.

A run's line, `Run <n>:`, is shown only if one of these is true:

- The run aborted or stopped, as every run with a failure attached has.
- The run has output of its own: its worker's stdout or stderr, or a message sent outside any suite.
- The run's test worker was assigned test classes (§ What did not finish or did not run), but the run did not run any of them, even as a nested suite. For example, in a module that sets `testBatchFrameworkTasks`, the only test class of a fork group can have the annotation `@DoNotDiscover`.

Under each module's line, such as `[core.test]`:

- The suites of every run whose line is not shown form one list, ordered by name. A suite that ran in several runs appears once for each, in order of the runs' numbers.
- Each run whose line is shown follows, in order of number, so `Run 10:` follows `Run 2:`. It contains its own suites, then its output, then `*** RUN ABORTED ***` or `*** RUN STOPPED ***` if the run aborted or stopped. Below that, in red and indented one level more, come the message and exception of the run's `RunAborted`, if it reported one, then each line of each failure attached to the run.
- The module's test classes that are not run follow its runs, ordered by name. Each has one line, with its fully qualified class name (§ What did not finish or did not run).
- The module's captured output (§ Captured output) comes next. Each line starts with `[stdout] ` or `[stderr] `. A line from stderr is yellow.
- If the module has failures, `*** MODULE ABORTED ***` comes last, in red, followed by each line of each failure, in red, indented one level more.

The root's line, `Consolidated tests:`, is shown only if a failure is attached to the root or output is captured against the root. The root's captured output follows its modules. If a failure is attached to the root, `*** CONSOLIDATED TESTS ABORTED ***` comes next, in red, followed by each line of each failure, in red, indented one level more.

The output ends with one *summary line*, in place of ScalaTest's own end-of-run summary. It is the counts line (§ Counts line) that gives the final counts. It counts the suites and tests of every run of the modules shown, and the modules' test classes that are not run. Anything that shows one of the texts in § What did not finish or did not run is counted as follows:

- A suite that shows `*** ABORTED *** (incomplete)` counts as aborted.
- A test class or suite that shows `*** NOT RUN ***`, with or without a reason in parentheses, counts only towards the expected number of suites, such as the 2 in `Suites: 1/2`.
- A test that shows any of these texts counts only towards the expected number of tests.
- The suites and tests that a line such as `(1 scope, 2 tests not run)` stands for count only towards the expected numbers.
- A module or scope is not counted.

For example, fork group 0 of `core.test` runs `samples.Zeta`, whose test writes `hello` to stdout, and fork group 1 runs `samples.Alpha`. In `mill scalatest/test core.test beta.test -- -s samples.Alpha -s samples.Zeta`, the suite matchers match no test class of `beta.test`, so it is left out. Run 1 has output of its own, so its line is shown; run 2's is not. The output, without its summary line, is:

```
[core.test]
  Alpha:
    - t
  Run 1:
    Zeta:
      - t
    [stdout] hello
```

A text such as `*** NOT RUN *** (could not start)` marks what did not finish or did not run (§ What did not finish or did not run). The text is at the end of the line of a module, scope or test, or of a test class that is not run. For a suite in a run, it is on a separate line below the suite's name and contents.

If a suite or scope aborted or did not run, nothing in it ran, and ScalaTest did not report an ignored test in it, the output does not list its contents. Instead, a line below it counts any suites, scopes and tests in it that did not run, other than ignored tests, such as `(1 scope, 2 tests not run)`.

In this example of `--halt-on-failure`, the first test of `CalculatorSpec` fails before `QueueSpec` and the tests of `web.test` have started. The command is `mill -j 1 scalatest/test core.test web.test --halt-on-failure`:

```
[core.test]
  Run 1:
    CalculatorSpec:
      - adds *** FAILED ***
        2 did not equal 3 (Calculator.scala:7)
      [info] The run method of a Suite is returning because a stop was requested.
      - divides *** NOT RUN *** (halt on failure)
      a memory *** NOT RUN *** (halt on failure)
        (1 scope, 2 tests not run)
    *** RUN STOPPED ***
  samples.QueueSpec *** NOT RUN *** (halt on failure)
[web.test] *** NOT RUN *** (halt on failure)
Suites: 1/2: 1 failed. Tests: 1/4: 1 failed
```

- The run of a failed test class is shown as stopped, even if there were no more tests to run, because its test worker stops the run at its first failure. If the run aborted, it is shown as aborted instead.
- If a test worker has stopped recording (§ Halting on failure), its run is shown as aborted, as it is without `--halt-on-failure`. The test classes that the test worker then did not start are *not run*, usually with the reason *could not start*.

A stop request through ScalaTest's `Stopper` stops the test's whole run. The test worker does not start any more suites. The run ends as stopped, and `scalatest/test` fails. Whatever the stop kept from starting is *not run*, usually with the reason *run stopped* (§ What did not finish or did not run). Other runs continue. With `--halt-on-failure`, `scalatest/test` halts after the stopped run has ended (§ Halting on failure). Under Mill's own test tasks, sbt and IDEs, a stop request stops only the test's suite, as in ScalaTest 3.2.20.

### What did not finish or did not run

If a test ends its JVM, a suite aborts or a run stops, other tests may not run. The output separates what was running at the time from what never started. To find the cause, look for what failed, aborted or stopped. A line that shows `*** NOT RUN ***` with a reason in parentheses is only a consequence.

In this example, `core.test` has two test classes and one test worker, the JVM process in which Mill runs them. The test `exits` of `LedgerSuite` calls `sys.exit(1)`. The command is `mill -j 1 scalatest/test core.test`:

```
[core.test]
  Run 1:
    LedgerSuite:
      - opens
      - exits *** ABORTED *** (incomplete)
      - closes *** NOT RUN *** (could not start)
      samples.LedgerSuite *** ABORTED *** (incomplete)
    *** RUN ABORTED ***
  samples.StatementSuite *** NOT RUN *** (could not start)
Suites: 1/2: 1 aborted. Tests: 1/3: 1 succeeded
```

The test `exits` was running when the JVM ended, so it and its suite are *incomplete*. The test `closes` and the test class `StatementSuite` never started, so they are *not run*.

The human-readable output shows each outcome and reason as the text in this table. The JSON output gives them as an `outcome` and a `reason` ([JSON.md](JSON.md) § Test node and § Test class not run).

| Text                                | Outcome | Reason            | A failure? | What can have it                           |
|-------------------------------------|---------|-------------------|------------|--------------------------------------------|
| `*** ABORTED *** (incomplete)`      | aborted | *incomplete*      | yes        | a suite, scope or test                     |
| `*** NOT RUN *** (could not start)` | not run | *could not start* | no         | a test class, suite, scope or test         |
| `*** NOT RUN *** (run stopped)`     | not run | *run stopped*     | no         | a test class, suite, scope or test         |
| `*** NOT RUN *** (halt on failure)` | not run | *halt on failure* | no         | a module, test class, suite, scope or test |
| `*** NOT RUN ***`                   | aborted | *not run*         | yes        | a suite, scope or test                     |

In this list, *it* is the module, test class, suite, scope or test that shows the text.

- *Incomplete* means that it ran, but nothing reports how it ended. Examples are:
  - a test that was running when its JVM ended or its suite aborted, and each scope around that test. If the JVM ended, each suite around that test is also incomplete;
  - the suite of a test class whose JVM ended while the suite was being built;
  - a suite whose `run` method a test calls directly, because such a suite does not report how it ends.
- *Could not start* means that it never ran, because of a failure elsewhere. Examples are:
  - a suite that contains it aborted, such as in `beforeAll`;
  - its test worker died, or could not start;
  - its run aborted before reaching it;
  - its module failed before it started a test worker;
  - no test worker took it from Mill's test queue, although `scalatest/test` had not halted. For example, the last test worker of its fork group died. If its module has not failed for another reason, the module has a failure that names it (§ How each module runs).
- *Run stopped* means that it never ran, because its run stopped before reaching it, such as after a stop request through ScalaTest's `Stopper` (§ Human-readable output).
- *Halt on failure* means that it never ran, because of `--halt-on-failure` (§ Halting on failure).
- `*** NOT RUN ***` with no reason in parentheses means that its own suite skipped it, such as a suite that overrides `runTests` and does not run all its tests.

More than one of these can seem to apply. For example, if a suite aborts after `scalatest/test` has halted on a failure, the suite's remaining tests have the reason *could not start*, not *halt on failure*. [JSON.md](JSON.md) § Test node and § Test class not run give the exact rules. An ignored test that never ran is shown as ignored, not as one of these.

A test worker records its run in a file, its *test event log*. If the test worker ends normally, but what `scalatest/test` reads from the log does not say how the run ended, the log is *lost* ([JSON.md](JSON.md) § Run node) and the run is aborted. This can happen when `scalatest/test` cannot read one of the log's lines. The output can then be wrong about what the log does not report. The main cases are:

- A suite, scope or test that ended can be shown as *incomplete*, even if it succeeded. A test that failed is then shown without its failure message.
- If the log does not list the tests of a suite, the output does not show them, even if one of them failed. If the suite is that of a test class, the output can still show the suite, as *incomplete*.
- A test class, nested suite or test that ran can be shown as *could not start*, if the log does not report that it started. For example, this happens to a test class if `-n` excluded all its tests. A test class is shown as *incomplete* instead if one of its tests reported a result or a suite in it aborted.
- What never ran can be shown as *could not start* although another reason applies, such as *run stopped*.

**Test classes.** Where the output shows a test class depends on whether a run *ran* it, which means that the run started to build the class's suite. [JSON.md](JSON.md) § Run node gives the exact rule, which differs if the run's test event log is lost.

- A test class that a run ran is among that run's suites. If the class has the annotation `@WrapWith`, its wrapper suite is shown instead. If the run did not report a suite for the class, such as when the JVM ended while the suite was being built, the output still shows a suite for it. That suite is named by the class's fully qualified class name and is *incomplete*.
- A test class that no run ran is directly under its module, after the module's runs. It is shown once, by its fully qualified class name, as *not run*.

The suites of a run whose line is not shown (§ Human-readable output) are also directly under the module. They usually have their suite names, such as `Alpha`, not their fully qualified class names.

The test classes *assigned* to a test worker are those that it took from Mill's test queue or, if the module sets `testBatchFrameworkTasks`, all those in the list that it was given (§ How each module runs).

The output does not show a test class directly under its module if:

- a run reported it as a suite, such as a suite nested in another test class. It is shown only there;
- it was assigned only to test workers that ended normally and whose runs completed. For example, a run passes over a test class with the annotation `@DoNotDiscover` that its test worker was given. This is not a failure;
- the module itself is not run, or failed before `scalatest/test` found its test classes, such as when it does not compile;
- `scalatest/test` cannot find out what became of it. The module then has a failure that names it (§ How each module runs);
- the module was not to run it, such as a test class that no suite matcher matches (§ Test arguments).

### JSON output

An `-fJ` file contains the JSON output, in the format [JSON.md](JSON.md) gives.

### Captured output

`scalatest/test` captures the output that the tasks it runs write outside any run, such as a compile's warnings, and withholds it from Mill's console. A task's output is captured against:

- the selected test module whose tests depend on the task, if exactly one does, such as that module's own compile. What Mill's test runner writes for a module outside any run, such as Mill's test discovery output, is also captured against that module;
- the root, for:
  - a task that the tests of two or more selected test modules depend on, or that none does;
  - what a task goes on writing after the module it would be captured against has ended, until `scalatest/test` stops capturing, such as the output of a process that the task left running in the background;
  - the task of `scalatest/test` itself;
  - what Mill writes directly to stdout or stderr, rather than through its logger ([JSON.md](JSON.md) § Root).

Each captured line is the text the task wrote, without Mill's prefix. Except in what Mill's test discovery writes, colour codes are removed, and a line is captured only if Mill's console would have shown it at Mill's log level. A line written to stdout is captured as stdout. A line written to stderr, or logged through Mill's logger at any level, is captured as stderr. Mill's line `[error] <task> task failed`, for a task `scalatest/test` runs, is neither captured nor shown.

Output is captured from when `scalatest/test` starts resolving its module selectors until every run has ended. Captured output goes to Mill's console, not to a node, if a module selector resolves to no test module, if the file of an `-f` with `P` cannot be created (§ Output files), if a check finds that a selected module cannot run (§ Module selectors), or if filter arguments leave every selected module without a test result and nothing has failed. Once `scalatest/test` stops capturing, whatever the tasks it runs go on writing, such as the output of a process that a task left running in the background, is dropped: it is neither captured nor shown. The output of other goals on the same `mill` command line goes to Mill's console.

**Errors.** If a test worker runs outside `scalatest/test`'s capture, its output goes to Mill's console and its module fails. The failure is attached to the worker's run or, if the worker had no run, to the module.

## The module directory

`scalatest/test` writes each selected module's files in its module directory in Mill's output folder (`out/` by default):

- `out/org.scalatest.mill.ConsolidatedScalatestModule/test.dest/<module>` when `mill scalatest/test` runs it;
- `runScalatest.dest/<module>` in a `ConsolidatedTest` module's own folder when that module runs it, such as `out/integrationTests/runScalatest.dest/core.it` for `integrationTests` (§ `ConsolidatedTest` modules).

`<module>` is the module's name as Mill writes it in a task name, such as `core.test`, or `core.3_3_8.test` for the `test` module of the cross module `core` at `3.3.8`.

- Each file and folder that Mill's `testOnly` or `testForked` would write in its task folder, such as each worker's working directory `sandbox`, is at the same relative path in the module directory. The exception is Mill's JUnit XML report: `scalatest/test` writes none, whatever the module's `testReportXml`.
- Each run discards every module directory that the previous run of the same command wrote, including those of modules it does not select. A run that then fails before any test starts, such as on its module selectors, also discards them.
- It leaves Mill's own `testForked` and `testOnly` task folders as they were.

## `ConsolidatedTest` modules

A `ConsolidatedTest` module is a module that sets the arguments of `scalatest/test`. A build defines one by mixing in the plugin's trait `org.scalatest.mill.ConsolidatedTest` and defining the trait's one abstract member, `arguments`, to return the module's argument value. For example, where `core` (§ Adding the plugin to a build) also defines a test module `it` the way it defines `test`:

```scala
object integrationTests extends org.scalatest.mill.ConsolidatedTest {
  import org.scalatest.mill.Scalatest.Consolidation

  def arguments: Consolidation.Arguments =
    Consolidation.select(core.it).n("samples.Slow").f(Consolidation.J, "reports/integration.json")
}
```

A `mill` command naming only the module, `mill integrationTests`, runs `scalatest/test` with the module's arguments. Here they are `core.it -fJ reports/integration.json -- -n samples.Slow`. `mill integrationTests.runScalatest` does the same.

- `scalatest/test` treats these arguments as it treats the arguments of `mill scalatest/test`, and fails on the same errors (§ Running `scalatest/test`), such as:
  - a thread count below 1;
  - a `-D` entry with an empty key or value;
  - two `-f` that name one file, as `.f(J).f(J.c)` do;
  - a module selector that resolves to no test module.
- A `mill` command naming a `ConsolidatedTest` module takes no further argument. `mill integrationTests core.test` fails, and no test runs.
- `scalatest/test` keeps its module directories in `runScalatest.dest` in the `ConsolidatedTest` module's own folder in Mill's output folder (§ The module directory).
- A build fails to compile where a test module mixes in `ConsolidatedTest`.
- A build fails to compile where a `ConsolidatedTest` module has one of these named `consolidated`:
  - a child module;
  - a task that is not a command;
  - a command without parameters.

  A command named `consolidated` that takes parameters compiles. Mill writes its result to `consolidated.json`, the file that `.f(J)` writes (§ The argument value).

A cross module becomes a `ConsolidatedTest` module when the trait that each of its modules extends mixes in `ConsolidatedTest`. A `mill` command naming one of its modules, such as `mill moduleTests[util]`, runs `scalatest/test` with the arguments that module sets:

```scala
object moduleTests extends Cross[ModuleTests]("core", "util")

trait ModuleTests extends Cross.Module[String], org.scalatest.mill.ConsolidatedTest {
  import org.scalatest.mill.Scalatest.Consolidation

  def arguments: Consolidation.Arguments = Consolidation.select(s"$crossValue.it")
}
```

### The argument value

The argument value is a chain of calls that starts at `Scalatest.Consolidation.select`. Each call returns a new argument value and leaves the one it is called on unchanged. A `ConsolidatedTest` module can therefore start from an argument value that the build defines elsewhere, such as `shared.o()`, without changing `shared`.

Each call names the argument it sets, and takes the argument's values as typed values, not as strings in the syntax of `scalatest/test`. `Scalatest.Consolidation` has the reporters `H`, `P` and `J`.

| Argument            | Method           | Alias                 | Takes                                                                              | A later call                                                             |
|---------------------|------------------|-----------------------|------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
| module selectors    | `select`         |                       | one or more test modules, or `String`s                                             | adds                                                                     |
| `-o`                | `.o`             | `.stdoutReporter`     | the reporter `H`, `P` or both, and any characters except `t`, or nothing           | fails                                                                    |
| `-f`                | `.f`             | `.fileReporter`       | a reporter, or `H` with `P`, any characters, and a path, optional with `H` or `J`  | adds                                                                     |
| `--halt-on-failure` | `.haltOnFailure` |                       | nothing                                                                            | has no effect                                                            |
| `-s`                | `.s`             | `.suite`              | a `String`                                                                         | adds                                                                     |
| `-D`                | `.D`             | `.config`             | one or more pairs of `String`s, key and value                                      | adds each new key, and replaces the earlier value of a key already given |
| `-n`                | `.n`             | `.includeTags`        | a `String`                                                                         | adds                                                                     |
| `-l`                | `.l`             | `.excludeTags`        | a `String`                                                                         | adds                                                                     |
| `-P`                | `.P`             | `.parallel`           | an `Int`, the thread count. It cannot set `-PC`                                    | replaces the earlier call                                                |
| `-m`                | `.m`             | `.membersOnly`        | a `String`                                                                         | adds                                                                     |
| `-w`                | `.w`             | `.wildcard`           | a `String`                                                                         | adds                                                                     |
| `-t`                | `.t`             | `.testName`           | a `String`                                                                         | adds                                                                     |
| `-z`                | `.z`             | `.testNameSubstring`  | a `String`                                                                         | adds                                                                     |
| `-F`                | `.F`             | `.spanScaleFactor`    | a `Double`                                                                         | replaces the earlier call                                                |
| `-T`                | `.T`             | `.testSortingTimeout` | a `Double`                                                                         | replaces the earlier call                                                |
| `-S`                | `.S`             | `.seed`               | a `Long`                                                                           | replaces the earlier call                                                |
| `-W`                | `.W`             | `.slowpokeDetection`  | two `Int`s                                                                         | replaces the earlier call                                                |

- A method and its alias are one method: a call to `.parallel` replaces an earlier call to `.P`.
- The order of `.s`, `.t` and `.z` matters. A `.t` or `.z` before any `.s` applies to every suite that runs, and one after a `.s` applies only to the suite of the latest `.s` before it (§ Test arguments). For example, `.s("samples.Alpha").t("pushes").s("samples.Beta")` runs only the test `pushes` of `samples.Alpha`, and every test of `samples.Beta`.
- `select` takes test modules as references in the build's code, such as:
  - `core.it`;
  - `foo("3.3.8").test` for the cross module `foo` at `3.3.8`;
  - in `build.mill`, `build.util.it` for the module `it` in the folder `util`.

  It also takes module selectors as strings, such as `select("__.it")`.
- `.o` sets the `-o`, and `.f` adds an `-f`. Each takes a reporter, or `H.P` or `P.H` for `H` with `P`. Any formatting and filtering characters follow the reporter, each after a `.`, in any order, such as `H.w.c` or `J.c`.
  - `w` follows any reporter except `J`.
  - `d` follows only `H`, with or without `P`.
  - `t` follows only `P`, with or without `H`, as in `P.t` or `H.P.t`. Only `.f` takes a reporter with `t`.
  - A filtering character follows any reporter except `P` without `H`.
- `.o` takes `H`, `P`, or `H` with `P`. `.o()` sets an `-o` alone, with no reporter. A chain without `.o` sets no `-o`.
- `.f` takes `H`, `P`, `J`, or `H` with `P`, then a path, such as `.f(J.c, "reports/integration.json")`. A path is a `String`, an `os.Path` or an `os.SubPath`. A relative path resolves against the workspace root.
- `.f` without a path takes `J`, `H`, or `H` with `P`, and names the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the `ConsolidatedTest` module's own folder in Mill's output folder, such as `out/integrationTests/consolidated.json` for the `ConsolidatedTest` module `integrationTests`.
- `.fileReporter` takes the same values as `.f`, with the path first where it takes one, such as `.fileReporter("reports/integration.json", J.c)` or `.fileReporter(J)`.
- `.haltOnFailure` makes `scalatest/test` halt on failure (§ Halting on failure), as in `Consolidation.select(core.it).haltOnFailure`.

A chain fails to compile, with the compiler's own error, where it gives:

- a reporter that the method does not take, such as `.o(J)`, `.o(P.t)` or `.f(P)`, or reporters that cannot be combined, such as `J.H`;
- a character that its reporter does not take, such as `J.w`;
- a module that is not a test module, such as `select(core)`.

## Results and failures

`scalatest/test` fails if a node of the consolidated output has failed: the root, a module, a run, or a suite, scope or test ([JSON.md](JSON.md)). A node has failed if:

- it has an outcome other than succeeded, ignored, pending, no tests matched or not run;
- a failure is attached to it, which only the root, modules and runs can have;
- one of its child nodes has failed.

It also fails on each error in § Running `scalatest/test`:

- before any test starts, if:
  - its arguments have an error;
  - a module selector resolves to no test module;
  - a check finds that a selected module cannot run;
  - an `-f` path is a folder, has a file as a parent folder, or has a file that `scalatest/test` cannot delete;
  - it cannot create the file of an `-f` with `P`;
- once every selected module has ended, if filter arguments leave all of them without a test result;
- once every run has ended, if it could not write an output file whole, even one that failed while the tests ran.

No tests run at all if a check finds that a selected module cannot run, or if filter arguments leave every selected module without a test result and nothing has failed. `scalatest/test` then does not write human-readable or JSON output, even to a file that also has progress output:

- Progress output on the console, or in a progress file, ends with counts of zero, `Suites: 0/0. Tests: 0/0`.
- A terse file is empty.
- An `-f` without `P` leaves nothing at its path.
- If a progress file or terse file could not be written whole, it is deleted, and the failure does not name it.

*Not run* is the outcome of a module, test class, suite, scope or test that never ran, because of a failure or a stop elsewhere. It is not a failure, so a module does not fail because it, or something in it, is not run. The one exception is a test class that no test worker took from Mill's test queue, although `scalatest/test` had not halted. Its module fails (§ How each module runs). § What did not finish or did not run gives the reasons. It also gives two cases that are failures, because their outcome is aborted: *incomplete*, and `*** NOT RUN ***` with no reason in parentheses.

If a goal before `scalatest/test` on the same `mill` command line fails and Mill's `--keep-going` is not given, `scalatest/test` does not run: it does not write any output, and leaves the file at each `-f` path as it was.

A root failure is a failure that `scalatest/test` attaches to the root, which is then aborted ([JSON.md](JSON.md) § Root). There are two kinds:

- a module's task fails after the module's tests ended without a failure. The root failure is `core.test failed after its tests ended: <error>`. The module's outcome does not change. Without `--halt-on-failure`, the other modules' tests still run;
- Mill's evaluation of the selected modules' checks or tests throws an exception. The root failure contains the exception's error.

If Mill's evaluation throws:

- If the exception came from the checks that `scalatest/test` makes before any test starts, the tests of the selected modules do not start.
- If it came from the modules' tests, the other modules' tests still run, because Mill waits for its other tasks to finish before it throws. With `--halt-on-failure`, they also run, unless another failure has halted `scalatest/test`.
- Each module that has neither started nor ended fails with `the tests did not run, because of a failure attached to the root`. Mill does not give any results when its evaluation throws. This failure therefore also applies to a module whose compile failed, and to a module that Mill did not start because `scalatest/test` had halted.
- `scalatest/test` writes the consolidated output once Mill's evaluation has thrown. Mill's evaluation waits for every running task before it returns or throws, so by then the tests of each module whose tests started have ended.

If a node of the consolidated output has failed, the failure of `scalatest/test` names what failed: `The root failed`, `The tests of alpha.test and broken.test failed`, or `The root and the tests of alpha.test and broken.test failed`. A line for each output file it could not write follows. If no node has failed, the failure contains only those lines.
