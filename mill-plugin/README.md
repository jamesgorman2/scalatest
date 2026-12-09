# ScalaTest's Mill plugin

The plugin `com.edc:scalatest-mill_mill1_3` adds the test command `mill scalatest/test`. It runs the tests of one or more JVM test modules and, once every run has ended, writes their results as one consolidated report, grouped by module and run: human-readable output on stdout and, on request, human-readable and JSON output in files. Test output therefore stays readable, by people and by tools, on parallel and multi-module runs. A build can also define a test command shortcut, a module that runs the test command with arguments the build sets (§ Test command shortcuts).

Each plugin release is a release of this fork. The plugin, the fork's ScalaTest artifacts and the consolidation library share one version, `3.2.20`.

## Requirements

- Mill 1.3.1 only.
- Test modules built with Scala 3.3 or later. The fork is built with Scala 3.3.8, so a test module on Scala 2, 3.1 or 3.2 cannot use it.
- JVM test modules. The test command refuses a Scala.js or Native test module (§ Module selectors).
- Test modules that test with this fork at the plugin's release: the dependencies Mill resolves for each hold `com.edc:scalatest-core_3` at `3.2.20`. The test command refuses a module testing with MUnit, uTest, upstream `org.scalatest:scalatest` or another release of this fork (§ Module selectors).

## Installation

The fork and the plugin are published only to the local Ivy repository, `~/.ivy2/local`. At the root of this repository, publish the fork; then, in `mill-plugin/`, publish the plugin:

```
sbt scalatestCompatible/publishLocal scalacticDotty/publishLocal scalatestDotty/publishLocal
cd mill-plugin
./mill --no-daemon plugin.publishLocal
```

On Windows, run `sbt.bat` and `mill.bat`. [CONTRIBUTING.md](CONTRIBUTING.md) § Publishing gives the steps in full.

## Adding the plugin to a build

The build runs Mill 1.3.1. Add the plugin to the header of its `build.mill`:

```
//| mvnDeps: ["com.edc::scalatest-mill::3.2.20"]
```

If the header already has `mvnDeps`, add `"com.edc::scalatest-mill::3.2.20"` to it.

A test module run by the test command must be built with Scala 3.3 or later and depend on this fork's `scalatest` at the plugin's release, directly or through a module or library it depends on:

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

A build names the plugin only in its `build.mill` header and in the build's code for its test command shortcuts, such as a shortcut's definition or an argument value that a shortcut starts from (§ Test command shortcuts). No test module's definition needs to name the plugin. Mill's own test tasks, such as `mill core.test`, behave as they do without it.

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

The command fails where a test fails (§ Results and failures). To also write the JSON output to a file, add `-fJ reports/tests.json`.

## Running the test command

```
mill scalatest/test <module selectors> [-o<letters><characters>] [-f<letters><characters> <path>]... [-- [<class globs>] [-- <framework arguments>]]
```

For example, `mill scalatest/test core.test util.test -fJ reports/tests.json -- 'samples.Alpha*' -- -n samples.Fast`.

### Module selectors

One or more module selectors, each a separate argument before the first `--`, in any order among the output arguments. `+` cannot join them, as Mill takes `+` to start its next goal. Each resolves to the modules it names, such as `__.test`, and keeps only the test modules among them, so `__` selects every test module. A test module that several selectors resolve to runs its tests once.

Every selected module's tests run, with the same class globs and framework arguments, whatever happens to the other modules' tests and whether or not Mill's `--keep-going` is given. A module's tests start once every selected module's dependencies have resolved and that module has compiled. They do not wait for another selected module to compile.

**Errors.** The test command fails before any test starts, writes no consolidated output, and leaves nothing at any `-fH` or `-fJ` path, when:

- no module selector is given;
- a module selector resolves to no module, or to no test module. The failure names the module selector;
- a selected test module cannot run: it is a Scala.js or Native module, it does not test with this fork at the plugin's release (§ Requirements), or its `testArgsDefault` holds an argument ScalaTest does not recognise (§ The module's own ScalaTest arguments). The failure lists each such module under `The test command cannot run these selected test modules:`. It also lists, under `The tests of these selected test modules cannot start:`, each other selected module whose tests are already known not to start, such as one whose dependencies fail to resolve, with the failure its module node would hold.

### Output arguments

At most one `-o`, which names stdout, and any number of `-f`, each followed by the path of the file it names (§ Output files). Each holds output letters: `H` for human-readable output, `J` for JSON output and `P` for progress output. An `-o` holds no output letter, `H`, `P`, or `H` with `P`. An `-f` holds `J`, `H`, `P`, or `H` with `P`. The test command accepts `P`, but writes no progress output and nothing to an `-fP` file.

An argument may also hold formatting and filtering characters, which apply only to the output it names. Under `-oHc -fH tests.txt`, stdout omits succeeded tests and `tests.txt` keeps them. The letters and characters of one argument form a set, so their order and repeats do not matter: `-oPH` is `-oHP`.

Stdout holds the human-readable output where the `-o` holds `H` or no `-o` is given, and is written after every `-f` file. An `-o` without `H`, such as a bare `-o`, `-oP` or `-ow`, leaves stdout without consolidated output. The tests still run and decide the result.

**Errors.** Where the test command is given an output argument it does not take, such as `-oJ`, `-oD`, `-fJH <path>`, `-fw <path>` or a second `-o`, it fails before any test starts, writes no consolidated output, and leaves each `-fH` and `-fJ` file as it was. The failure states the output arguments it takes.

### Output files

Each `-fH` and `-fJ` writes its output to the file at its path once every run has ended, whatever the tests' outcomes. A relative path resolves against the workspace root, the folder holding `build.mill`, and missing parent folders are created. Once the arguments are accepted, any file already at such a path is deleted. An `-fP` file is neither deleted nor written.

- `-fJ <path>` writes the JSON output (§ JSON output).
- An `-f` with `H`, such as `-fH <path>`, writes the human-readable output as an `-o` with the same characters writes it to stdout, without Mill's prefix, such as `1] `. Colour is written as ANSI escape codes. Each line ends with the platform's line separator.

**Errors.**

- An `-f` with no path, such as an `-fH` as the last argument, an `-f` whose path is not valid, such as one holding a character the platform does not allow, or two `-f` whose paths are the same once resolved and their `.` and `..` segments removed: the test command fails before any test starts, writes no consolidated output, and leaves each `-fH` and `-fJ` file as it was. The failure names the argument and the path.
- A folder at an `-fH` or `-fJ` path, or a file there that cannot be deleted: the test command deletes the files in the order of the arguments, and fails at that path before any test starts, naming it. The files before it are deleted, and those after it are left as they were.
- A file that cannot be written: every other output is still written, and a partly written file is deleted. The test command fails, naming each file it cannot write, one to a line. A file or symbolic link put at the path after the arguments are accepted, such as by a test, also cannot be written, and is left as it was.

### Formatting and filtering characters

The formatting characters apply to an `-o` or `-f` with `H`. On an `-fJ`, they leave the JSON output unchanged.

- `w` writes no colour of its own. Escape codes that the tests write are still written as they are. Without `w`, each failed node's own lines are red: its line, the lines of its closing event's throwable, and the lines that show its outcome, its outcome message and any failure attached to it. A failed node's messages, its captured output and the summary line keep their colours.
- `d` ends the line of each node that has a duration with the duration in parentheses, as ScalaTest's `-oD` does, such as `- pushes (12 milliseconds)`. The root, a module whose tests started, a run, a suite, a test, and a scope that has both an opening and a closing event can have a duration ([JSON.md](JSON.md) § Test node).

The filtering characters apply to an `-o` or `-f` with `H`, and to an `-fJ`. Each omits one kind of node or message from the output its argument names:

- `c` omits succeeded tests. Where a test was executed more than once, it omits each execution that succeeded.
- `x` omits ignored tests, `e` pending tests, and `r` pending scopes.
- `o` omits info messages, and `m` markup messages.

For every filtering character:

- A node that a character names is kept as a header where a node beneath it is kept, such as a pending scope holding a failed test under `r`, or a succeeded test that runs a suite under `c`.
- A scope that has not failed is omitted, at any depth, where all its child scopes and tests are omitted. A scope that has failed is kept. A scope with no child scope or test is kept unless a character names it.
- Modules, runs and suites are never omitted.
- The messages of an omitted node, or of a node kept as a header, are omitted. No character names a note or an alert, so these are omitted only with their node.
- The human-readable output's summary line still counts every suite and test.

### Class globs and framework arguments

The arguments after the first `--` are class globs, then framework arguments after a second `--`, as `mill <module>.testOnly` reads them. Apart from the arguments each run receives (below), each selected module runs as `mill <module>.testOnly <class globs> -- <framework arguments>` runs it where class globs are given, and as `mill <module>.testForked <framework arguments>` runs it where none is.

Where class globs are given, only the test classes whose fully qualified name matches at least one of them run. A class glob without `*` matches only the name equal to it, and each `*` matches any run of characters, including none, as in `-- 'samples.Alpha*'`.

The test command accepts a framework argument only in one of these forms:

- `-D` with a config map entry joined to it, such as `-Dcolour=blue`;
- `-P` with a thread count of 1 or more joined to it, such as `-P4`;
- `-n`, `-l`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` or `-W`, followed by the values ScalaTest's runner takes with it, such as `-n samples.Fast`.

Every run receives the module's own ScalaTest arguments that reach the run (§ The module's own ScalaTest arguments), then the framework arguments in the order given. A framework argument therefore takes effect over a module argument wherever ScalaTest takes the later of two arguments, as for two `-D` entries with one key. ScalaTest's runner takes the setting of `-P`, `-F`, `-T`, `-S` and `-W` from one argument only, so a framework argument with one of these flags replaces each module argument with that flag, whereas Mill's `testOnly` and `testForked` pass both on.

**Errors.**

- A framework argument in none of the forms above, such as `-oD`, `-s`, `foo`, a third `--`, `-n` with no value after it, `-W` followed by anything but two integers, `-D` with no config map entry or with an empty key or value, `-P0` or a bare `-P`: the test command fails before any test starts, writes no consolidated output, and leaves each `-fH` and `-fJ` file as it was. The failure names the argument.
- One of the flags above, alone or with its value joined to it, before the first `--`, or anywhere if no `--` is given: the same, and the failure says the test command takes these flags only after a second `--`.
- Class globs that match no test class of a module, or that leave a module with no test result once its workers have ended, as `-- samples.Alpha1 -- -z nothing-matches` does where no test of `samples.Alpha1` has `nothing-matches` in its name: the module fails (§ Results and failures) with the failure Mill's `testOnly` gives, `Test selector does not match any test: <class globs>`, then `Run discoveredTestClasses to see available tests`. Where none matches, no test of the module runs. Where the module is left with no test result, the test command leaves this failure out if a fork group or test worker of the module has failed (§ How each module runs).

### The module's own ScalaTest arguments

A module's own ScalaTest arguments, its `testArgsDefault`, reach each run only where they are one of the flags that § Class globs and framework arguments accepts, with their values. Every other flag, including every reporter flag, is withheld.

**Errors.** Where a selected module's `testArgsDefault` holds an argument ScalaTest's runner does not recognise, the test command fails before any test starts, as for a module it cannot run (§ Module selectors). The failure names the module and each unrecognised argument.

## How each module runs

Each module's tests run in the test workers that Mill's `testForked` starts for each fork group that holds a test class to run, or that `testOnly` starts for each such group where class globs are given. A module that does not set `testForkGrouping` has one fork group. Where no class glob is given, a module with no test class still runs one worker.

- A module that does not set `testBatchFrameworkTasks` runs through Mill's test queue. With `testParallelism` on (the default), Mill starts a fork group's first worker, then a further worker only where a test class remains in the group's queue, up to the lesser of Mill's `--jobs` and the number of the group's test classes to run. The group's workers run in parallel. With `testParallelism` off, each fork group gets one worker, and the workers run one after another.
- A module that sets `testBatchFrameworkTasks` gets one worker for each fork group, whatever its `testParallelism`. The worker is given the group's class list as `testForkGrouping` gives it, less the classes no class glob matches. The workers of different fork groups run in parallel.

Each worker receives the environment that a worker of Mill's own `testOnly` or `testForked` receives when that task starts from the test command's `mill` command line. Where the module's `propagateEnv` is on, that is the environment `mill` started in, overlaid by the module's `allForkEnv`, which by default holds its `forkEnv` and the variables Mill adds, such as `MILL_WORKSPACE_ROOT`. That environment holds the variables that the `mill` launcher set for the test command's own `mill` command line, not those of the command that started a running Mill daemon. Where `propagateEnv` is off, it is the module's `allForkEnv` alone.

**Errors.** In each case below, the module fails (§ Results and failures): its node in the consolidated output is aborted with the failure given ([JSON.md](JSON.md) § Module), and the other modules' tests still run.

- The module's dependencies fail to resolve, or a task that its tests depend on fails, such as its compile. The module's tests do not start. The failure holds the resolution's error, or names each failed task as Mill writes its name, with that task's error.
- Mill's test discovery for the module throws. The failure holds the error.
- Laying out a fork group's files fails, or starting or running a test worker fails, such as `Starting worker 0 of fork group 1 failed: <error>`.
- A test worker started a process that ended before any run existed in it: `A process ended before any run existed in it`.
- A test worker's test event log cannot be read, or holds a line that cannot be decoded.
- Two of the module's fork groups would share a `processFolder`, as where each runs only the same test class or, on a case-insensitive filesystem, only classes whose names differ only in case; or two or more hold a test class to run and the test command cannot tell whether the filesystem is case-insensitive. No test of the module runs.

A test worker that dies leaves a failed node: its run, which is aborted unless it had already aborted or stopped ([JSON.md](JSON.md) § Run node), or, where no run existed in it, its module.

## Output

### Human-readable output

A run's number is its `number` in [JSON.md](JSON.md) § Run node. A run's line, `Run <n>:`, is shown only where the run aborted or stopped, or has output of its own: its worker's stdout or stderr, or a message sent outside any suite. Under each module's line, such as `[core.test]`:

- The suites of every run whose line is not shown form one list, ordered by name. A suite that ran in several runs appears once for each, in order of the runs' numbers.
- Each run whose line is shown follows, in order of number, so `Run 10:` follows `Run 2:`. It holds its own suites, then its output, then `*** RUN ABORTED ***` or `*** RUN STOPPED ***` where the run aborted or stopped.
- The module's captured output (§ Captured output) follows its runs. Each line is prefixed with `[stdout] `, or with `[stderr] ` and the whole line in yellow.
- Where the module has failures, `*** MODULE ABORTED ***` comes last, in red, followed by each line of each failure, in red, indented one level more.

The root's line, `Consolidated tests:`, is shown only where a failure is attached to the root or output is captured against the root. The root's captured output follows its modules. The output ends with one summary line that counts the suites and tests of every run. ScalaTest prints no end-of-run summary of its own under the test command, but still does under Mill's own test tasks.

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

A stop request that a test makes through ScalaTest's `Stopper` stops its whole run: the run's worker starts no further suite, the run ends stopped, and the test command fails. Other runs are not stopped. Under Mill's own test tasks, sbt and IDEs, a stop request stops only the suite that made it, as in ScalaTest 3.2.20.

### JSON output

An `-fJ` file holds the JSON output, in the format [JSON.md](JSON.md) gives.

### Captured output

The test command captures the output that the tasks it runs write outside any run, such as a compile's warnings, and withholds it from Mill's console. A task's output is captured against:

- the selected test module whose tests depend on the task, where exactly one does, such as that module's own compile. What Mill's test runner writes for a module outside any run, such as Mill's test discovery output, is also captured against that module;
- the root, for a task that the tests of two or more selected test modules depend on, or that none depends on; for the test command's own task; and for what Mill writes directly to stdout or stderr, rather than through its logger, on the test command's thread or in work that thread hands to Mill's task pool.

Each captured line is the text the task wrote, without Mill's prefix. Except in what Mill's test discovery writes, colour codes are removed, and a line is captured only where Mill's console would have shown it at Mill's log level. A line written to stdout is captured as stdout. A line written to stderr, or logged through Mill's logger at any level, is captured as stderr. Mill's line `[error] <task> task failed`, for a task the test command runs, is neither captured nor shown.

Output is captured from when the test command starts consolidating the selected modules' results until every run has ended. What the tasks it runs write earlier, such as a compile's output, is held and captured once consolidating starts, or goes to Mill's console if the test command stops before then. All other output goes to Mill's console, including the test command's own earlier output and the output of other tasks named on the same `mill` command line.

**Errors.** Where the test command fails to capture a test worker's output, that output goes to Mill's console, and the module fails (§ How each module runs) with a failure that begins `Capturing the output of worker <i> of fork group <n> failed`.

## The module folder

The test command writes each selected module's files in its module folder in Mill's output folder (`out/` by default):

- `out/org.scalatest.mill.TestCommandModule/modules/<module>` when `mill scalatest/test` runs it;
- `modules/<module>` in the shortcut's own folder when a test command shortcut runs it, such as `out/integrationTests/modules/core.it` for the shortcut `integrationTests` (§ Test command shortcuts).

`<module>` is the module's name as Mill writes it in a task name, such as `core.test`, or `core.3_3_8.test` for the `test` module of the cross module `core` at `3.3.8`.

- Each file and folder that Mill's `testOnly` or `testForked` would write in its task folder, such as each worker's working directory `sandbox`, is at the same relative path in the module folder. The exception is Mill's JUnit XML report: the test command writes none, whatever the module's `testReportXml`.
- Once it has resolved its module selectors and checked that it can run every selected test module, the test command deletes everything an earlier test command left in each selected module's folder. It does so before any test starts, including for a module whose tests do not start, as where its compile fails or no class glob matches.
- A test command that fails on its arguments (such as a framework argument it does not accept), on a module selector, or on a selected test module it cannot run leaves every module folder as it was.
- It leaves Mill's own `testForked` and `testOnly` task folders as they were.

## Test command shortcuts

A test command shortcut is a module that sets the test command's arguments. A build defines one by mixing in the plugin's trait `org.scalatest.mill.TestCommandShortcut` and defining the trait's one abstract member, `arguments`, to return the shortcut's argument value. For example, where `core` (§ Adding the plugin to a build) also defines a test module `it` the way it defines `test`:

```scala
object integrationTests extends org.scalatest.mill.TestCommandShortcut {
  import org.scalatest.mill.Scalatest.Consolidation

  def arguments: Consolidation.Arguments =
    Consolidation.select(core.it).n("samples.Slow").f(Consolidation.J, "reports/integration.json")
}
```

A `mill` command naming only the shortcut, `mill integrationTests`, runs the test command with the shortcut's arguments. Here they are `core.it -fJ reports/integration.json -- -- -n samples.Slow`. `mill integrationTests.runTestCommand` does the same.

- The test command treats these arguments as it treats the arguments of `mill scalatest/test`, and refuses those it refuses there (§ Running the test command), such as:
  - a thread count below 1;
  - a `-D` entry with an empty key;
  - two `-f` that name one file, as `.f(J).f(J.c)` do;
  - a module selector that resolves to no test module.
- A `mill` command naming a test command shortcut takes no further argument. `mill integrationTests core.test` fails, and no test runs.
- The test command keeps its module folders under the shortcut's own folder in Mill's output folder (§ The module folder).
- A build fails to compile where a test module mixes in `TestCommandShortcut`.
- A build fails to compile where a test command shortcut has one of these named `modules` or `consolidated`:
  - a child module;
  - a task that is not a command;
  - a command without parameters.

  A command named `consolidated` that takes parameters compiles. Mill writes its result to `consolidated.json`, the file that `.f(J)` writes (§ The argument value).

A cross module becomes a test command shortcut when the trait that each of its modules extends mixes in `TestCommandShortcut`. A `mill` command naming one of its modules, such as `mill moduleTests[util]`, runs the test command with the arguments that module sets:

```scala
object moduleTests extends Cross[ModuleTests]("core", "util")

trait ModuleTests extends Cross.Module[String], org.scalatest.mill.TestCommandShortcut {
  import org.scalatest.mill.Scalatest.Consolidation

  def arguments: Consolidation.Arguments = Consolidation.select(s"$crossValue.it")
}
```

### The argument value

The argument value is a chain of calls that starts at `Scalatest.Consolidation.select`. Each call returns a new argument value and leaves the one it is called on unchanged. A shortcut can therefore start from an argument value that the build defines elsewhere, such as `shared.o()`, without changing `shared`.

Each call names the argument it sets, and takes the argument's values as typed values, not as strings in the test command's syntax. `Scalatest.Consolidation` holds the output letters `H`, `P` and `J`.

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
- `.f` without a path takes `J`, `H`, or `H` with `P`. It names the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the shortcut's own folder in Mill's output folder, such as `out/integrationTests/consolidated.json` for the shortcut `integrationTests`.
- `.fileReporter` takes the same values as `.f`, with the path first where it takes one, such as `.fileReporter("reports/integration.json", J.c)` or `.fileReporter(J)`.

A chain fails to compile, with the compiler's own error, where it gives:

- output letters that the method does not take, such as `.o(J)`, or that cannot be combined, such as `J.H`;
- a character that its output letters do not take, such as `J.w`;
- a module that is not a test module, such as `select(core)`.

## Results and failures

The test command fails where a node of the consolidated output has failed ([JSON.md](JSON.md)): the root, a module, a run, or a suite, scope or test. A node has failed where it has a failing outcome, any outcome other than succeeded, ignored or pending; where a failure is attached to it, as only to the root and to modules; or where one of its child nodes has failed. It also fails before any test starts on what it refuses (the **Errors** of § Running the test command), and on an output file it cannot write (§ Output files).

Where a goal before the test command on the same `mill` command line fails and Mill's `--keep-going` is not given, the test command does not run: it writes no consolidated output and leaves the file at each `-fH` and `-fJ` path as it was.

A root failure is an exception that cannot be attributed to a module, a run or a test, such as one that Mill's evaluation of the selected modules' tests throws, or that evaluation returning while a module's tests are still running. Once one occurs:

- the test command attaches a failure to the root, and the root is aborted ([JSON.md](JSON.md) § Root). For an exception, the failure holds the exception's error. For a module whose tests are still running, it is `the tests of <module> were still running when Mill's evaluation of the selected modules' tests returned`;
- no selected module's tests start. A module whose tests never started, and that has no failure of its own, fails with `the tests did not run, because of a failure attached to the root`;
- the test command waits until the tests of each module whose tests started have ended, then writes the consolidated output.

Unless an `-fH` or `-fJ` file cannot be written, a test command that fails once it has written the consolidated output names what failed: `The root failed`, `The tests of alpha.test and broken.test failed`, or `The root and the tests of alpha.test and broken.test failed`.
