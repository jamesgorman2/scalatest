# ScalaTest's Mill plugin

The plugin `com.edc:scalatest-mill_mill1_3` adds the command `scalatest/test`. It runs the tests of one or more JVM test modules, waits for every run to end, then writes one consolidated output grouped by module and run: human-readable output on stdout and, on request, human-readable or JSON output in files. The consolidated output is a tree of nodes: the root holds a node for each module, which holds its runs, which hold their suites, scopes and tests. This keeps test output readable, by people and by tools, on parallel and multi-module runs. A build can also define a `ConsolidatedTest` module, a module that runs `scalatest/test` with arguments the build sets (§ `ConsolidatedTest` modules).

The plugin, the fork's ScalaTest artifacts and the consolidation library are released together, as version `3.2.20`.

## Requirements

- Mill 1.3.1 only.
- Test modules built with Scala 3.3 or later. The fork is built with Scala 3.3.8, so a test module on Scala 2, 3.1 or 3.2 cannot use it.
- JVM test modules. `scalatest/test` refuses a Scala.js or Native test module (§ Module selectors).
- Test modules that depend, directly or transitively, on this fork's `com.edc:scalatest-core_3` at `3.2.20`, as Mill resolves their dependencies. `scalatest/test` refuses a module testing with MUnit, uTest, upstream `org.scalatest:scalatest` or another release of this fork (§ Module selectors).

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

`mill scalatest/test core.test` runs the tests of `core.test` from the build above. Once every run has ended, stdout holds the module's suites and tests, then a summary line. Without Mill's prefix on each line, it reads:

```
[core.test]
  AlphaSpec:
    - adds
  ZetaSpec:
    - subtracts
Suites: 2 of 2 completed, 0 aborted. Tests: 2 of 2 run: succeeded 2, failed 0, canceled 0, ignored 0, pending 0
```

The command fails if a test fails (§ Results and failures). To also write the JSON output to a file, add `-fJ reports/tests.json`.

## Running `scalatest/test`

```
mill scalatest/test <module selectors> [-o<letters><characters>] [-f<letters><characters> <path>]... [-- [<class globs>] [-- <framework arguments>]]
```

For example, `mill scalatest/test core.test util.test -fJ reports/tests.json -- 'samples.Alpha*' -- -n samples.Fast`.

Unless an error below says otherwise, each error in this section stops `scalatest/test` before any test starts. `scalatest/test` then writes no consolidated output and leaves each `-fH` and `-fJ` file as it was.

### Module selectors

Give one or more module selectors before the first `--`, as separate arguments, in any order with the output arguments. Do not join them with `+`: Mill reads `+` as the start of its next goal. Each selector, such as `__.test`, selects the test modules among the modules it resolves to, so `__` selects every test module. A module selected more than once runs once.

Every selected module runs with the same class globs and framework arguments, even if another module fails, with or without Mill's `--keep-going`. A module's tests start once it has compiled and every selected module's dependencies have resolved. They do not wait for other modules to compile.

**Errors.** `scalatest/test` checks the module selectors after it deletes each `-fH` and `-fJ` file (§ Output files), so these errors leave nothing at those paths.

- No module selector is given.
- A module selector resolves to no module, or to no test module. The failure names the module selector.
- A selected test module cannot run because:
  - it is a Scala.js or Native module;
  - it does not depend on this fork at the plugin's release (§ Requirements);
  - its `testArgsDefault` holds an argument that ScalaTest does not recognise (§ The module's own ScalaTest arguments).

  The failure lists each such module under `scalatest/test cannot run these selected test modules:`. Under `The tests of these selected test modules cannot start:`, it also lists each other selected module whose tests are already known not to start, such as one whose dependencies fail to resolve, with the failure its module node would hold.

### Output arguments

Give at most one `-o`, for stdout, and any number of `-f`, each followed by the path of its file (§ Output files). Each holds output letters:

- `H`: human-readable output.
- `J`: JSON output. Only an `-f` takes it, and not with another letter.
- `P`: progress output. `scalatest/test` accepts it, but writes no progress output, not even to an `-fP` file.

An `-o` may also hold no letter.

An argument may also hold formatting and filtering characters, which apply only to the output it writes. Under `-oHc -fH tests.txt`, stdout omits succeeded tests and `tests.txt` keeps them. The order and repeats of an argument's letters and characters do not matter: `-oPH` is `-oHP`.

Stdout gets the human-readable output if `-o` holds `H` or no `-o` is given. It is written after every `-f` file. An `-o` without `H`, such as `-o`, `-oP` or `-ow`, writes nothing to stdout, but the tests still run and decide the result.

**Errors.** An output argument `scalatest/test` does not take, such as `-oJ`, `-oD`, `-fJH <path>`, `-fw <path>` or a second `-o`. The failure states the output arguments it takes.

### Output files

Each `-fH` and `-fJ` writes its output to the file at its path once every run has ended, whatever the tests' outcomes. A relative path resolves against the workspace root, the folder holding `build.mill`, and missing parent folders are created. Once the arguments are accepted, any file already at such a path is deleted. An `-fP` file is neither deleted nor written.

- `-fJ <path>` writes the JSON output (§ JSON output).
- An `-f` with `H` writes what an `-o` with the same characters writes to stdout, without Mill's line prefix, such as `1] `. Colour is written as ANSI escape codes, and lines end with the platform's line separator.

**Errors.**

- An `-f` with no path, such as an `-fH` as the last argument. The failure names the argument.
- An `-f` whose path is not valid, such as one holding a character the platform does not allow. The failure names the argument, the path and the reason.
- Two `-f` whose paths are the same once resolved and their `.` and `..` segments removed. The failure names both arguments and the path.
- A folder, or a file that cannot be deleted, at an `-fH` or `-fJ` path. The failure names the path. Files are deleted in argument order, so files at earlier paths are deleted and those at later paths are left as they were.
- A file that cannot be written once every run has ended, including anything put at the path after the arguments are accepted, such as by a test. Every other output is still written, and a partly written file is deleted. Anything put at the path is left as it was. `scalatest/test` fails, naming each unwritten file on its own line.

### Formatting and filtering characters

The formatting characters apply to an `-o` or `-f` with `H`. On an `-fJ`, they leave the JSON output unchanged.

- `w` turns off the plugin's colour. Escape codes that tests write are kept. Without `w`, a failed node's line, its exception and stack trace, and the lines showing its outcome, outcome message and failures are red. Its messages, its captured output and the summary line keep their colours.
- `d` ends the line of each node that has a duration with the duration in parentheses, as ScalaTest's `-oD` does, such as `- pushes (12 milliseconds)`. Each node's `duration` in [JSON.md](JSON.md) says when the node has one.

The filtering characters apply to an `-o` or `-f` with `H`, and to an `-fJ`. Each omits one kind of node or message from the output its argument writes:

- `c` omits succeeded tests. If a test was executed more than once, it omits each execution that succeeded.
- `x` omits ignored tests, `e` pending tests, and `r` pending scopes.
- `o` omits info messages, and `m` markup messages.

For every filtering character:

- A node that a character omits is kept as a header if a node beneath it is kept, such as a pending scope holding a failed test under `r`, or a succeeded test that runs a suite under `c`.
- A scope is omitted, at any depth, if all its child scopes and tests are omitted, unless it has failed. An empty scope is kept unless a character omits it.
- Modules, runs and suites are never omitted.
- The messages of an omitted node, or of a node kept as a header, are omitted. Notes and alerts are omitted only with their node.
- The human-readable output's summary line still counts every suite and test.

### Class globs and framework arguments

The arguments after the first `--` are class globs, then framework arguments after a second `--`, as `mill <module>.testOnly` reads them. With class globs, each module runs as `mill <module>.testOnly <class globs> -- <framework arguments>` runs it. Without them, it runs as `mill <module>.testForked <framework arguments>` runs it. The exception is the module's own arguments (below).

If class globs are given, only test classes whose fully qualified name matches a class glob run. `*` matches any characters, including none, as in `-- 'samples.Alpha*'`.

`scalatest/test` accepts a framework argument only in one of these forms:

- `-D` with a config map entry joined to it, such as `-Dcolour=blue`;
- `-P` with a thread count of 1 or more joined to it, such as `-P4`;
- `-n`, `-l`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` or `-W`, followed by the values ScalaTest's runner takes with it, such as `-n samples.Fast`.

Each run receives the module's own ScalaTest arguments (§ The module's own ScalaTest arguments), then the framework arguments in order. A framework argument therefore overrides a module argument wherever ScalaTest uses the later of two, as for two `-D` entries with one key. A framework argument with `-P`, `-F`, `-T`, `-S` or `-W` replaces the module's arguments with that flag.

**Errors.**

- A framework argument in none of the forms above, such as `-oD`, `-s`, `foo`, a third `--`, `-n` with no value, `-W` without two integers, `-D` with an empty key or value, or `-P0`. The failure names the argument.
- One of the flags above, alone or with its value joined to it, before the first `--`, or anywhere if no `--` is given. The failure says `scalatest/test` takes these flags only after a second `--`.
- Class globs that match no test class of a module. No test of the module runs, and the module fails (§ Results and failures), with the failure Mill's `testOnly` gives, `Test selector does not match any test: <class globs>`, then `Run discoveredTestClasses to see available tests`. The other modules' tests still run.
- Class globs are given, but no test of the module reports a result, as with `-- samples.Alpha1 -- -z nothing-matches`. The module fails as above, unless a fork group or worker of the module has failed (§ How each module runs).

### The module's own ScalaTest arguments

Only the flags in a module's `testArgsDefault` that § Class globs and framework arguments accepts reach each run, with their values. Other flags, including reporter flags, are dropped.

**Errors.** A selected module's `testArgsDefault` holds an argument ScalaTest's runner does not recognise. `scalatest/test` fails as for a module it cannot run (§ Module selectors). The failure names the module and each unrecognised argument.

## How each module runs

Each module's tests run in the test workers that Mill's `testForked`, or `testOnly` when class globs are given, starts for each fork group with a test class to run. A module that does not set `testForkGrouping` has one fork group. If no class glob is given, a module with no test class still runs one worker. Each test worker hosts at most one ScalaTest run. A module's runs are numbered from 1, by fork group, then by worker.

- A module that does not set `testBatchFrameworkTasks` runs through Mill's test queue. With `testParallelism` on (the default), Mill starts a fork group's first worker, then a further worker only if a test class remains in the group's queue, up to the lesser of Mill's `--jobs` and the number of the group's test classes to run. The group's workers run in parallel. With `testParallelism` off, each fork group gets one worker, and the workers run one after another.
- A module that sets `testBatchFrameworkTasks` gets one worker for each fork group, whatever its `testParallelism`. The worker is given the group's class list as `testForkGrouping` gives it, less the classes no class glob matches. The workers of different fork groups run in parallel.

Each worker gets the environment that a worker of Mill's own `testOnly` or `testForked` would get from the same `mill` command line. If the module's `propagateEnv` is on, that is the environment of the `mill` command line that runs `scalatest/test`, not that of a running Mill daemon, overlaid by the module's `allForkEnv`. By default, `allForkEnv` holds the module's `forkEnv` and the variables Mill adds, such as `MILL_WORKSPACE_ROOT`. If `propagateEnv` is off, it is the module's `allForkEnv` alone.

If a test worker dies, its run is aborted, unless it had already aborted or stopped ([JSON.md](JSON.md) § Run node). If the worker had no run, its module fails.

**Errors.** In each case below, the module fails (§ Results and failures): its node in the consolidated output is aborted with the failure given ([JSON.md](JSON.md) § Module), and the other modules' tests still run.

- The module's dependencies fail to resolve, or a task that its tests depend on fails, such as its compile. The module's tests do not start. The failure holds the resolution's error, or names each failed task as Mill writes its name, with that task's error.
- Mill's test discovery for the module throws. The failure holds the error.
- Laying out a fork group's files fails, or starting or running a test worker fails, such as `Starting worker 0 of fork group 1 failed: <error>`.
- A test worker started a process that ended before any run existed in it: `A process ended before any run existed in it`.
- A test worker's test event log cannot be read, or holds a line that cannot be decoded.
- Two of the module's fork groups would share a `processFolder`, as when each runs only the same test class or, on a case-insensitive filesystem, only classes whose names differ only in case. No test of the module runs.
- Two or more of the module's fork groups hold a test class to run, and `scalatest/test` cannot tell whether the filesystem is case-insensitive. No test of the module runs.

## Output

### Human-readable output

A run's line, `Run <n>:`, is shown only if the run aborted or stopped, or has output of its own: its worker's stdout or stderr, or a message sent outside any suite. Under each module's line, such as `[core.test]`:

- The suites of every run whose line is not shown form one list, ordered by name. A suite that ran in several runs appears once for each, in order of the runs' numbers.
- Each run whose line is shown follows, in order of number, so `Run 10:` follows `Run 2:`. It holds its own suites, then its output, then `*** RUN ABORTED ***` or `*** RUN STOPPED ***` if the run aborted or stopped.
- The module's captured output (§ Captured output) follows its runs. Each line is prefixed with `[stdout] `, or with `[stderr] ` and the whole line in yellow.
- If the module has failures, `*** MODULE ABORTED ***` comes last, in red, followed by each line of each failure, in red, indented one level more.

The root's line, `Consolidated tests:`, is shown only if a failure is attached to the root or output is captured against the root. The root's captured output follows its modules. The output ends with one summary line that counts the suites and tests of every run, in place of ScalaTest's own end-of-run summary.

For example, fork group 0 of `core.test` runs `samples.Zeta`, whose test writes `hello` to stdout, and fork group 1 runs `samples.Alpha`. In `mill scalatest/test core.test beta.test -- 'samples.*a'`, the class glob matches no test class of `beta.test`. Run 1 has output of its own, so its line is shown; run 2's is not. The output, without its summary line, is:

```
[beta.test]
  *** MODULE ABORTED ***
    Test selector does not match any test: samples.*a
    Run discoveredTestClasses to see available tests
[core.test]
  Alpha:
    - t
  Run 1:
    Zeta:
      - t
    [stdout] hello
```

A stop request through ScalaTest's `Stopper` stops the test's whole run. The worker starts no further suite, the run ends stopped, and `scalatest/test` fails. Other runs continue. Under Mill's own test tasks, sbt and IDEs, a stop request stops only the test's suite, as in ScalaTest 3.2.20.

### JSON output

An `-fJ` file holds the JSON output, in the format [JSON.md](JSON.md) gives.

### Captured output

`scalatest/test` captures the output that the tasks it runs write outside any run, such as a compile's warnings, and withholds it from Mill's console. A task's output is captured against:

- the selected test module whose tests depend on the task, if exactly one does, such as that module's own compile. What Mill's test runner writes for a module outside any run, such as Mill's test discovery output, is also captured against that module;
- the root, for:
  - a task that the tests of two or more selected test modules depend on, or that none does;
  - the task of `scalatest/test` itself;
  - what Mill writes directly to stdout or stderr, rather than through its logger ([JSON.md](JSON.md) § Root).

Each captured line is the text the task wrote, without Mill's prefix. Except in what Mill's test discovery writes, colour codes are removed, and a line is captured only if Mill's console would have shown it at Mill's log level. A line written to stdout is captured as stdout. A line written to stderr, or logged through Mill's logger at any level, is captured as stderr. Mill's line `[error] <task> task failed`, for a task `scalatest/test` runs, is neither captured nor shown.

Output is captured from when `scalatest/test` starts consolidating the selected modules' results until every run has ended. Output that the tasks it runs write before then, such as a compile's, is held, and captured once consolidating starts. If `scalatest/test` stops before then, that output goes to Mill's console. The output of other goals on the same `mill` command line goes to Mill's console.

**Errors.** If `scalatest/test` fails to capture a test worker's output, that output goes to Mill's console, and the module fails (§ How each module runs) with a failure that begins `Capturing the output of worker <i> of fork group <n> failed`.

## The module folder

`scalatest/test` writes each selected module's files in its module folder in Mill's output folder (`out/` by default):

- `out/org.scalatest.mill.TestCommandModule/modules/<module>` when `mill scalatest/test` runs it;
- `modules/<module>` in the `ConsolidatedTest` module's own folder when a `ConsolidatedTest` module runs it, such as `out/integrationTests/modules/core.it` for the `ConsolidatedTest` module `integrationTests` (§ `ConsolidatedTest` modules).

`<module>` is the module's name as Mill writes it in a task name, such as `core.test`, or `core.3_3_8.test` for the `test` module of the cross module `core` at `3.3.8`.

- Each file and folder that Mill's `testOnly` or `testForked` would write in its task folder, such as each worker's working directory `sandbox`, is at the same relative path in the module folder. The exception is Mill's JUnit XML report: `scalatest/test` writes none, whatever the module's `testReportXml`.
- Once it has checked its module selectors and every selected test module, and before any test starts, `scalatest/test` empties each selected module's folder. This includes a module whose tests then do not start, such as one whose compile fails.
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

A `mill` command naming only the module, `mill integrationTests`, runs `scalatest/test` with the module's arguments. Here they are `core.it -fJ reports/integration.json -- -- -n samples.Slow`. `mill integrationTests.runScalatest` does the same.

- `scalatest/test` treats these arguments as it treats the arguments of `mill scalatest/test`, and refuses those it refuses there (§ Running `scalatest/test`), such as:
  - a thread count below 1;
  - a `-D` entry with an empty key;
  - two `-f` that name one file, as `.f(J).f(J.c)` do;
  - a module selector that resolves to no test module.
- A `mill` command naming a `ConsolidatedTest` module takes no further argument. `mill integrationTests core.test` fails, and no test runs.
- `scalatest/test` keeps its module folders under the `ConsolidatedTest` module's own folder in Mill's output folder (§ The module folder).
- A build fails to compile where a test module mixes in `ConsolidatedTest`.
- A build fails to compile where a `ConsolidatedTest` module has one of these named `modules` or `consolidated`:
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

Each call names the argument it sets, and takes the argument's values as typed values, not as strings in the syntax of `scalatest/test`. `Scalatest.Consolidation` holds the output letters `H`, `P` and `J`.

| Argument         | Method     | Alias                 | Takes                                                                               | A later call                                                             |
|------------------|------------|-----------------------|-------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
| module selectors | `select`   |                       | one or more test modules, or `String`s                                              | adds                                                                     |
| `-o`             | `.o`       | `.stdoutReporter`     | output letters and characters, or nothing                                           | replaces the earlier call                                                |
| `-f`             | `.f`       | `.fileReporter`       | output letters and characters and a path, or `J`, `H`, or `H` with `P`, and no path | adds                                                                     |
| class globs      | `.classes` |                       | one or more `String`s                                                               | adds                                                                     |
| `-D`             | `.D`       | `.config`             | one or more pairs of `String`s, key and value                                       | adds each new key, and replaces the earlier value of a key already given |
| `-n`             | `.n`       | `.includeTags`        | a `String`                                                                          | adds                                                                     |
| `-l`             | `.l`       | `.excludeTags`        | a `String`                                                                          | adds                                                                     |
| `-P`             | `.P`       | `.parallel`           | an `Int`, the thread count                                                          | replaces the earlier call                                                |
| `-m`             | `.m`       | `.membersOnly`        | a `String`                                                                          | adds                                                                     |
| `-w`             | `.w`       | `.wildcard`           | a `String`                                                                          | adds                                                                     |
| `-t`             | `.t`       | `.testName`           | a `String`                                                                          | adds                                                                     |
| `-z`             | `.z`       | `.testNameSubstring`  | a `String`                                                                          | adds                                                                     |
| `-F`             | `.F`       | `.spanScaleFactor`    | a `Double`                                                                          | replaces the earlier call                                                |
| `-T`             | `.T`       | `.testSortingTimeout` | a `Double`                                                                          | replaces the earlier call                                                |
| `-S`             | `.S`       | `.seed`               | a `Long`                                                                            | replaces the earlier call                                                |
| `-W`             | `.W`       | `.slowpokeDetection`  | two `Int`s                                                                          | replaces the earlier call                                                |

- A method and its alias are one method: a call to `.parallel` replaces an earlier call to `.P`.
- The `-D` keys keep the order in which each was first given.
- `select` takes test modules as references in the build's code, such as:
  - `core.it`;
  - `foo("3.3.8").test` for the cross module `foo` at `3.3.8`;
  - in `build.mill`, `build.util.it` for the module `it` in the folder `util`.

  It also takes module selectors as strings, such as `select("__.it")`.
- `.o` sets the `-o`, and `.f` adds an `-f`. Each takes one value that starts with its output letters: `H`, `P`, `J`, or `H.P` or `P.H` for `H` with `P`. Formatting and filtering characters follow the letters, each after a `.`, in any order, such as `H.P.w` or `J.c`.
  - `w` follows any output letters except `J`.
  - `d` follows only output letters that include `H`.
  - A filtering character follows any output letters except `P` alone.
- `.o` takes `H`, `P`, or `H` with `P`. `.o()` sets an `-o` with no output letter. A chain without `.o` sets no `-o`.
- `.f` takes `J`, `H`, `P`, or `H` with `P`, then a path, such as `.f(J.c, "reports/integration.json")`. A path is a `String`, an `os.Path` or an `os.SubPath`. A relative path resolves against the workspace root.
- `.f` without a path takes `J`, `H`, or `H` with `P`. It names the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the `ConsolidatedTest` module's own folder in Mill's output folder, such as `out/integrationTests/consolidated.json` for the `ConsolidatedTest` module `integrationTests`.
- `.fileReporter` takes the same values as `.f`, with the path first where it takes one, such as `.fileReporter("reports/integration.json", J.c)` or `.fileReporter(J)`.

A chain fails to compile, with the compiler's own error, where it gives:

- output letters that the method does not take, such as `.o(J)`, or that cannot be combined, such as `J.H`;
- a character that its output letters do not take, such as `J.w`;
- a module that is not a test module, such as `select(core)`.

## Results and failures

`scalatest/test` fails if a node of the consolidated output has failed: the root, a module, a run, or a suite, scope or test ([JSON.md](JSON.md)). A node has failed if:

- its outcome is not succeeded, ignored or pending;
- a failure is attached to it, which only the root and modules can have;
- one of its child nodes has failed.

It also fails on each error in § Running `scalatest/test`. It fails before any test starts on the arguments, module selectors and modules it refuses, or on a folder, or a file it cannot delete, at an `-fH` or `-fJ` path. It fails once every run has ended on an output file it cannot write.

If a goal before `scalatest/test` on the same `mill` command line fails and Mill's `--keep-going` is not given, `scalatest/test` does not run: it writes no consolidated output and leaves the file at each `-fH` and `-fJ` path as it was.

A root failure is an exception that cannot be attributed to a module, a run or a test, such as one that Mill's evaluation of the selected modules' tests throws. Mill's evaluation of the selected modules' tests returning while a module's tests are still running is also a root failure. Once one occurs:

- `scalatest/test` attaches a failure to the root, and the root is aborted ([JSON.md](JSON.md) § Root). For an exception, the failure holds the exception's error. For a module whose tests are still running, it is `the tests of <module> were still running when Mill's evaluation of the selected modules' tests returned`;
- no selected module's tests start. A module whose tests never started, and that has no failure of its own, fails with `the tests did not run, because of a failure attached to the root`;
- `scalatest/test` waits until the tests of each module whose tests started have ended, then writes the consolidated output.

If `scalatest/test` fails after writing the consolidated output, and every file was written, the failure names what failed: `The root failed`, `The tests of alpha.test and broken.test failed`, or `The root and the tests of alpha.test and broken.test failed`.
