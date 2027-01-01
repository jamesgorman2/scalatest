---
kind: mill-build-tooling
description: How Mill 1.x, its bootstrap scripts, testkit, test runners, BSP server and plugin API misbehave or constrain a build. Read before running Mill from GitBash on Windows, writing a Mill plugin or its integration tests, tuning a parallel test run or trusting its failures, driving Mill's BSP server, reading a nested evaluation's logger calls, probing Mill internals, inspecting a meta-build's classpath, trusting a test that checks if code compiles, or fixing a compile error that contradicts the source.
---

<learning>
date: 2026-11-14
---
On Windows, Mill's `sh` bootstrap script `mill`, run from GitBash, stops with `This native mill launcher supports only Linux and macOS.` Run `mill.bat` instead; GitBash starts it directly.
</learning>

<learning>
date: 2026-11-14
---
On Windows, `mill.testkit.IntegrationTester` (Mill 1.3.1) cannot start a Mill executable built by `JavaModule.assembly` (`out.jar`) or `JavaModule.launcher` (`run`). `launcher` writes an extensionless script, valid as both shell and batch; `assembly` writes a jar with such a script prepended. `CreateProcess` rejects both, and `os.call` fails with `CreateProcess error=193, %1 is not a valid Win32 application`.

In a separate task, copy the `launcher` script to a `.bat` file, and pass that path as the tester's `millExecutable`. Off Windows, pass the `launcher` script itself.
</learning>

<learning>
date: 2026-11-14
---
`mill --meta-level 1 show compileClasspath` lists the meta-build's classpath, including the jars a `build.mill` header's `//| mvnDeps` adds. Use it to check that a plugin and its dependencies reached the meta-build.

`show` prints each `PathRef` as `ref:v0:<hash>:<path>` or `qref:v1:<hash>:<path>`; on Windows the path holds a drive colon. Read the output with `upickle.default.read[Seq[mill.api.PathRef]]`, never by splitting on `:`.

A Maven-layout repository, such as a `publishLocalTestRepo` folder, stores a jar under one folder per group part (`com/edc/…`); the local Ivy repository, under one folder for the whole group (`com.edc/…`).
</learning>

<learning>
date: 2026-11-14
---
In Mill 1.3.1, a `Task.Command` taking a `mill.api.Evaluator` parameter, declared outside Mill's own sources, fails `Discover[this.type]` with `No mainargs.TokensReader[mill.api.Evaluator] found for parameter ...` when the reader is not in scope where the `Discover` is derived. Mill's own modules get the reader through `import mill.{Task, given}` or `mill.util.TokenReaders.*`.

Import `mill.util.TokenReaders.millEvaluatorTokenReader` in the file that declares the `Discover`, such as an `ExternalModule`'s. A module trait that a build mixes in needs no import: the build's generated code imports `mill.util.TokenReaders.given` where it derives the build root's `Discover`. An import in the trait's file is unused, and fails compilation under `-Werror`.
</learning>


<learning>
date: 2026-11-14
---
A Scala 3 file declaring `package <name>` and that package's package object, such as one extending `mill.api.ExternalModule.Alias`, fails to compile with `Cyclic reference involving val <import>` when the file has any import: the package object's members are in scope where the file's imports resolve.

Write no import in that file; name each type from `_root_`, such as `_root_.mill.api.ExternalModule.Alias`.
</learning>

<learning>
date: 2026-11-14
---
`mill.testkit.IntegrationTester.EvalResult`'s `out` and `err` (Mill 1.3.1) strip every ANSI escape sequence and trim the text, so a test of colour that reads them sees none, even under `--color true`.

Read the process's own output, `evalResult.result.out.text()` and `evalResult.result.err.text()`, to test colour.
</learning>

<learning>
date: 2026-11-27
---
A Mill module's `compileMvnDeps` reach neither its runtime classpath nor its `ScalaTests` test module's classpath. A Mill plugin that depends on Mill through `compileMvnDeps` therefore has no Mill or os-lib classes in its unit tests unless the test module adds them to its own `mvnDeps`. This repository's `plugin.test` adds os-lib, at the version Mill uses, and `mill-core-api-daemon`, but no other Mill library.

Where a case class's companion object holds a method that builds a `Task.Anon`, a unit test calling the case class's `apply` compiles but fails at run time with `java.lang.NoClassDefFoundError: mill/api/Task`, and the suite aborts.

Keep Mill types, such as `Task`, out of classes under unit test; os-lib types are fine. Do the Mill wiring, such as setting `os.Inherit.out`, in the class that calls Mill. Build a task in an object that no unit test loads, not in the companion of a class under unit test. Test that wiring under testkit.
</learning>

<learning>
date: 2026-11-16
---
Mill 1.3.1's BSP server answers every `buildTarget/test` request with the JSON-RPC error `Internal error.`, logging `scala.MatchError: (of class build_.package_$)` from `mill.bsp.worker.MillBspEndpoints.buildTargetTest`. It maps the evaluators' root modules with a partial `case m: BspModuleApi`, and a build's root module (`package build`) is not one. It would also test only targets that are root modules. No test runs.

A test of `buildTarget/test` on Mill 1.3.1 can only compare the error response. Catch the `ExecutionException` whose cause is `org.eclipse.lsp4j.jsonrpc.ResponseErrorException` and record its `getResponseError`.
</learning>

<learning>
date: 2026-11-16
---
To drive Mill 1.3.1's BSP server from a test:

- Spawn `<mill executable> --bsp --jobs 1` in the workspace. This is the argv `--bsp-install` writes to `.bsp/mill-bsp.json`.
- Connect with `ch.epfl.scala:bsp4j:2.2.0-M2`, the version Mill's BSP worker is built with.
- Give lsp4j's `Launcher.Builder` a Scala trait extending `BuildServer`, `ScalaBuildServer` and `JvmBuildServer` as the remote interface.
- Send `build/initialize`, then `build/initialized`, before any request, and `build/shutdown`, then `build/exit`, at the end.

`--bsp` without `--no-daemon` runs through the regular Mill daemon and shares the regular `out/` folder. A test that compares two sessions must stop the daemon between them (`IntegrationTester.removeProcessIdFile()`, with the tester in daemon mode) and remove the module's `out/` folder, or the second session finds the first one's compiled classes and sends no compile notifications.

`buildTarget/scalaTestClasses` is deprecated in bsp4j; calling it under `-Werror` needs `@nowarn("cat=deprecation")`.
</learning>

<learning>
date: 2027-01-01
---
With its ticker on, Mill 1.3.1 re-renders each line a task writes through `Task.log.streams.out` when it adds its prefix (such as `1] `):

- where Mill colours its console output, the prefix itself is coloured, as `ESC[34m1]ESC[39m `;
- an ANSI reset `ESC[0m` in the task's line comes out as `ESC[39m`;
- a reset directly followed by another colour is dropped: `ESC[36mAESC[0mESC[31mB` comes out as `ESC[36mAESC[31mB`; each character keeps its colour;
- a colour that repeats the one already in effect is dropped: `ESC[36mAESC[0mESC[36mB` comes out as `ESC[36mAB`.

Text that must have the same colour sequences on Mill's console as in a file must not have adjacent pieces of one colour. Join them before rendering. The resets still differ.

The task's own colours reach stdout under `--color false` too. `mill.testkit.IntegrationTester` runs with `--ticker false`, which hides these effects, so pass `--ticker true` to test what a user sees. A test comparing colours on prefixed lines must:

- allow colour sequences around the prefix;
- treat `39` as a foreground reset;
- for a line of several colours, remove each reset directly followed by a colour from both actual and expected before comparing.
</learning>

<learning>
date: 2027-01-01
---
`mill.testkit.IntegrationTester` (Mill 1.3.1) runs Mill with `--ticker false`. Without the ticker, Mill puts no prefix such as `1] ` on the lines a task writes, so a test of what a user sees at a console misses the prefix.

To test the prefix, pass `--ticker true` ahead of the task in the arguments to `eval`; Mill takes the later flag. Under the ticker:

- Mill may put the task's name after the prefix on the first line the task writes: a task `banner` printing `building banner` shows as `1] banner building banner`. Assert that a line holds a prefix and ends with the text, never that it is the prefix followed by the text.
- Mill writes to stderr, with the task's prefix, a line naming the task when it starts and again with its duration when it ends (`1] mymodule/mytask`, `1] mymodule/mytask 3s`).
- When checking which lines carry a task's prefix, allow those task-name lines on stderr by matching them exactly: the prefix and the task's name, optionally followed by a space and a duration. Matching on the prefix and task name alone also passes the task's own first line, which carries the task's name too.

`--ticker true` does not make Mill redraw its progress prompt: without a terminal, Mill prints the whole prompt to stderr as plain lines once every 60 s. In a run shorter than that, the only status line is the final one (`146/146, 1 FAILED] …`). `testForked` still writes its task's progress line naming the class it runs (`146] core.test.testForked Running Test Class samples.QueueFlatSpec`) to stderr, but never a count such as `1/1 completed`. A test can show the class-name progress line, but cannot assert that Mill's progress count is absent; observe it under a pseudo-terminal.
</learning>

<learning>
date: 2026-11-18
---
Mill 1.3.1, through its bootstrap scripts and its launcher (`mill.launcher.MillLauncherMain`), takes the current working directory as the workspace root and never searches upward for `build.mill`. Run from a folder below the workspace root, it creates an `out` folder there, finds no build, and fails to resolve any task or external module the build adds, with errors such as `Cannot resolve external module <name>/`. `mill.testkit.IntegrationTester.eval(..., cwd = <subfolder>)` behaves the same.

A requirement or test that runs `mill` from a folder below the workspace root cannot pass under Mill 1.3.1. Inside a task, resolve a relative path argument against `mill.api.BuildCtx.workspaceRoot`, which under Mill 1.3.1 is always the folder `mill` was run from.
</learning>

<learning>
date: 2026-11-18
---
Under Mill's `testForked`, several test classes run in each worker JVM, and the ScalaTest `Tests: succeeded N` and `Suites: completed N` summary lines can repeat a worker's running total after each class (successive lines read 9, 12, 15, 18, 18). Summing those lines over a run gives a total that changes from run to run with no source change (218, then 205, for the same tests).

`out/<module>/testForked.dest/test-report.xml` miscounts too. Some test cases are repeated, and which ones changes from run to run: the same 126 tests gave 132 entries in one run and 134 in the next. Its `classname` attribution also shifts between runs.

Count tests as the distinct `<testcase>` names in that report, and read failures, errors and skips from it. Never sum the summary lines.
</learning>

<learning>
date: 2026-11-19
---
In Mill 1.3.1, `mill.javalib.TestModuleUtil.runTestFuture(filteredClassCount, groupCount, groupFolder, testClassQueueFolder, groupName, maxProcessLength, paddedGroupIndex, processIndex)` is public, on the `@experimental` class, and starts one worker of Mill's own test queue:

- it chooses the worker's `processFolder` (`groupFolder / worker-<i>` where `testParallelism` is on and `filteredClassCount != 1`, else `groupFolder`), claims the worker's first class and calls `callTestRunnerSubprocess` on the same instance;
- in that parallel case it forks through `Task.fork.async` of the instance's constructor `TaskCtx`, with Mill's priorities; otherwise it runs the worker synchronously on the calling thread and returns a completed future;
- the future's third element is `None` where a worker other than index 0 found the queue empty and started no JVM.

A plugin that needs per-worker framework arguments or a per-worker `TaskCtx` can build one `TestModuleUtil` per worker and call `runTestFuture` on each, rather than copying Mill's scheduler. Lay out each group's queue with `prepareTestClassesFolder` first. `waitForFutures` and result handling are `private[mill]`: await every future yourself, and do not treat a worker that started no JVM as a process that died.
</learning>

<learning>
date: 2026-11-19
---
In Mill 1.3.1, a test module that sets `testBatchFrameworkTasks` runs through the `private` `TestModuleUtil.runTestBatchScheduler`, not through the test queue. It differs from the test queue as follows:

- it runs no `ZincOp.GetTestTasks` discovery: each fork group's worker is given the group's classes exactly as `testForkGrouping` gives them, including classes that do not exist;
- each fork group holding a class gets one worker, in the group's folder (no `worker-<i>` folder), with `Left(classList)` as the selector;
- the workers are forked through `Task.fork.async(groupFolder, groupLabel, "", priority = -1)` whenever more than one group holds a class, whatever `testParallelism` says; a single group runs on the calling thread;
- where no group holds a class, fork group 0 runs with an empty `test-classes` queue and `claim` folder (`Right((None, queue, claimFolder))`), because `Left(Nil)` would select every class;
- it writes `result.log` as `(0L, 0L)` before starting each worker.

A plugin that must start the same processes calls the public `callTestRunnerSubprocess` itself and reproduces these rules; it cannot reuse `runTestFuture`, which always drives the queue.
</learning>

<learning>
date: 2026-11-19
---
In Mill 1.3.1, a test worker's process folder is:

- `<task>.dest` with one fork group, or `<task>.dest/<group folder>` with several;
- plus `worker-<i>` where `testParallelism` is on and the module selects anything other than exactly one test class in total (zero classes included);
- never `worker-<i>` under `testBatchFrameworkTasks`.

Where `testSandboxWorkingDir` is true (the default), the worker JVM starts in `<process folder>/sandbox`.

A testkit `IntegrationTester` defaults `baseWorkspacePath` to `os.pwd`. Unless `MILL_TEST_SHARED_OUTPUT_DIR` is set, it puts each test build's workspace in a new `baseWorkspacePath/run-<n>` folder. With both defaults, an integration test run by an outer build's `testForked` gets the workspace `<outer process folder>/sandbox/run-<n>`. The test build's own workers run under that workspace's `out` folder by the same rules.

A path taken from the test build's processes, such as `user.dir`, can therefore hold a `worker-<i>` segment from the outer build, the test build, both or neither. Reading the first or last `worker-<i>` segment of the whole path can silently report the outer worker. Read the segment only from the part of the path after the test build's workspace path; if there is none, the worker ran in its group folder.
</learning>

<learning>
date: 2026-12-02
---
Under `testParallelism`, Mill 1.3.1's test queue varies between invocations on every platform. It may run a fork group's classes in one worker or split them across several, so which worker runs which class varies. On Windows it also sometimes runs one test class in several workers; each writes a `CLAIM` for it in its `claim.log`.

This race rarely shows when a scenario runs alone. It shows readily in a tag-filtered run (`testForked -n <tag>`), where most test classes have nothing to run and their workers finish at once: the first slow class can then run in many workers. In one such run with 16 workers, one class ran in 5, giving 14 report entries and a summed ScalaTest summary of 14 for 10 distinct tests. It also shows in full runs: a class can run in two workers in one run and in one worker in the next. The duplicate runs inflate the summed summaries and the report's entries, and the extra copies compete for CPU.

In the console log, a duplicated class's output appears once under each worker's prefix (such as `13] ` and `15] `), so the same scenario reads as having run twice. This is the race, not a defect in the code under test.

- An integration test that compares output across invocations, or expects a fixed number of runs, must not depend on the queue. Mill's default is `testParallelism = true`, so set `def testParallelism = false` in the fixture unless parallel workers are what the test is about.
- Never total a run from the console log's per-worker `Tests: succeeded` lines. Read per-test results from `out/<module>/testForked.dest/test-report.xml`, or from the `results` list in `out/<module>/testForked.json`; both hold the duplicate runs, so count distinct test names. In a tag-filtered run, expect duplicate runs of the first slow class.
</learning>

<learning>
date: 2026-11-20
---
In Mill 1.3.1, `<module>.testForked <fully qualified class>` does not filter the run: `testForked`'s arguments go to the test framework, and every discovered class still runs. To run only some classes, use `<module>.testOnly <class> [<class> ...]`.

`testOnly` writes its report to `out/<module>/testOnly.dest/test-report.xml`, not `testForked.dest`, so read results from there after a filtered run.
</learning>

<learning>
date: 2026-11-22
---
`mill.testkit.IntegrationTester` (Mill 1.3.1) starts its Mill executable directly, not through the `mill.bat` bootstrap script. The test build's processes therefore never see the variables `mill.bat` sets, such as `MILL_PARAMS`: its arguments, less a leading `--no-daemon`, `-i`, `--bsp` or similar. Passing a copy of `mill.bat` as the tester's `millExecutable` does not fix this, as the tester adds `--ticker false`, which then reaches `MILL_PARAMS`.

To test what `mill.bat` sets, call `mill.bat` with `os.call` in the tester's workspace, with the tester's `millTestSuiteEnv` and:

- `MILL_VERSION` set to a version ending in `-jvm`, such as `1.3.1-jvm`, so that `mill.bat` runs `<download folder>\<MILL_VERSION>.bat`;
- `MILL_FINAL_DOWNLOAD_FOLDER` set to a folder holding a copy of the tester's Mill executable under that name, so that `mill.bat` runs it rather than downloading a release.

Pass `--no-daemon` first for a run without the daemon; `mill.bat` leaves it out of `MILL_PARAMS`. With the tester in daemon mode, the tester's `close()` also stops the daemon `mill.bat` started, as both use the workspace's `out/mill-daemon` folder.
</learning>

<learning>
date: 2026-11-22
---
Mill 1.3.1 writes a cross module's name with dots, not brackets, both in task names and in `Segments.render` (so `module.moduleSegments.render`). The `test` module of the cross module `core` at `3.3.8` is `core.3_3_8.test`, and its task is `core.3_3_8.test.testForked`. Each `.`, `/` and `:` in a cross value becomes `_`. Mill's command line still accepts `core[3.3.8].test`, and `Segments.renderBracketSyntax` gives that form.

A requirement, folder name or test that expects `core[3.3.8].test` as "the name Mill writes in a task name" is wrong under Mill 1.3.1. Check a cross name before writing it into a specification by running the build's checked-in launcher from the build's folder, such as `./mill.bat --no-daemon resolve 'core[3.3.8].test._'`.
</learning>

<learning>
date: 2026-11-23
---
In Mill 1.3.1, `mill.javalib.TestModuleUtil.runTests` raises `testOnly`'s `Test selector does not match any test: <selectors>` in only two places:

1. before any worker starts, where the class globs and test discovery leave no class in any fork group;
2. after its scheduler returns `Result.Success` with no `TestResult`.

It skips the second check whenever laying out a fork group fails or any worker does not succeed:

- `prepareTestClassesFolder`, which writes a fork group's `test-classes` queue before its workers start, throws out of `runTests` when it fails;
- a worker that throws, as where writing its `testargs` or spawning its JVM fails, propagates the exception out of `runTests`;
- a worker whose JVM exits without writing `out.json`, as where it dies, gives `Result.Failure("Test reporting Failed: … does not exist")`, and `processTestResults` returns the joined failure.

A plugin that matches `testOnly`'s failures must decide, for each of these cases, whether to add the no-match failure. `testOnly` adds it after none of them: only where every worker ended with a result and none held a test.
</learning>

<learning>
date: 2027-01-01
---
In Mill 1.3.1 with the ticker on (`--ticker true`) and output that is not a terminal, such as a testkit `IntegrationTester` run, Mill's prompt logger prints its prompt lines to stderr every 60 s while tasks run. Each line shows a running task's prompt key, its name, its time and the detail `logger.ticker` last set, such as `1-144] Task.Anon@6342ff7f(<enclosing method>) 3s samples.QueueFlatSpec`.

- Every task gets a prompt line, anonymous tasks and exclusive commands included, and so does each `Task.fork.async` body. A `ticker` call on that task's or body's logger therefore reaches the console.
- Each `Evaluator.execute`, a nested one included, ends by clearing every prompt line. A `ticker` call on the logger of an exclusive command therefore shows nothing after the command's first nested `execute` has ended, on a terminal too. To keep a line through several nested evaluations, pass each `execute` a logger whose prompt calls `setPromptLine` again after `clearPromptStatuses`.
- `TestModuleUtil.runTestFuture`, where it runs a worker on the calling thread, calls `ticker` with each test class the worker claims, on the logger of the `TaskCtx` it was built with.

To keep test class names off the console, a plugin that runs Mill's test workers inside an anonymous task of its exclusive command must build `TestModuleUtil` with a `TaskCtx` whose logger:

- drops `ticker`;
- has a prompt that drops `setPromptDetail`. A logger Mill builds over it, such as a `Task.fork.async` body's, calls `setPromptDetail` instead of `ticker`.

This repository's plugin wraps the anonymous task's own log in `TickerDroppingLogger`. The lines Mill's test runner writes through that log are then the anonymous task's output.
</learning>

<learning>
date: 2026-11-27
---
A Mill module trait that declares `object test extends ScalaTests, ...` gives every module that extends it the same test module definition. Scala cannot override an `object`, so no module can change one of its test module's tasks, such as `testForkGrouping`, without copying the whole trait.

Where modules share test settings but one may need its own, declare the settings as an inner trait of the module trait (`trait SharedTests extends ScalaTests, TestModule.ScalaTest { ... }`) and have each module declare `object test extends SharedTests`. A module can then override a task of its own test module: `object test extends SharedTests { def testForkGrouping = ... }`. This applies equally to a test fixture build that a scenario edits.
</learning>

<learning>
date: 2026-11-27
---
In Mill 1.3.1, `mill.javalib.CoursierModule.Resolver` resolves dependencies in two ways that take different resolution parameters:

- `classpath(deps, sources, artifactTypes, resolutionParamsMapOpt, ...)` downloads every artifact. `JavaModule.resolvedRunMvnDeps` calls it on `coursierDependencyTask().withConfiguration(runtime)`, with a map that sets `withDefaultConfiguration(runtime)` and the Gradle `org.gradle.usage` runtime variant attribute.
- `resolution(deps)` fetches metadata only and returns the `coursier.core.Resolution`, but takes no parameter map: it resolves with the module's `resolutionParams` unchanged.

For a metadata-only resolution in the runtime configuration, either:

1. Bypass `millResolver`. `mill.javalib.Lib.resolveDependenciesMetadataSafe` is public, fetches metadata only and takes `resolutionParams`. `CoursierModule.Resolver`'s constructor is public, and so is every module task `millResolver` builds it from: `allRepositories`, `bindDependency`, `mapDependencies`, `resolutionCustomizer`, `coursierCacheCustomizer`, `resolutionParams`, `checkGradleModules` and `coursierConfigModule().coursierConfig()`. Pass those tasks' values to `resolveDependenciesMetadataSafe`, or to a new `Resolver` and call its `resolution`, with `resolutionParams` mapped as `resolvedRunMvnDeps` maps it. This keeps `resolvedRunMvnDeps`'s parameters but ignores a module's override of `millResolver`.
2. Call `millResolver().resolution`, which keeps a module's override but not `resolvedRunMvnDeps`'s parameters. Name the configuration on the root dependency yourself: `coursierDependencyTask().copy(variantSelector = VariantSelector.ConfigurationBased(Configuration.runtime))`. Mill gives every dependency of a module's Coursier project a configuration. Only a dependency or BOM that names none, or a Gradle module variant under `checkGradleModules`, can then resolve differently from `resolvedRunMvnDeps`.
</learning>

<learning>
date: 2026-11-28
---
In Mill 1.3.1, `CoursierModule.Resolver.resolution` calls `.get` on the `Result` that `Lib.resolveDependenciesMetadataSafe` returns. A failed resolution therefore throws a `RuntimeException` from inside the task's body, and the evaluation records the task as `ExecResult.Exception`, not `ExecResult.Failure`. The exception's message is Coursier's error, which begins and ends with a line break.

An exception from test discovery can reach `ExecResult.Exception` as `mill.api.daemon.Result.SerializedException`:
- With `javaHome` or discovery runtime options, discovery runs in a JVM worker subprocess, and `MillRpcClient` rebuilds every link of the returned cause chain as a `SerializedException` (`mill/rpc/MillRpcClient.scala`). `JvmWorkerImpl.apply` picks the subprocess when either is non-empty. Mill's own `discoveredTestClasses` passes `testDiscoverRuntimeOptions`, which `QuarkusModule` overrides with a non-empty value.
- With neither, discovery runs in Mill's process inside `Jvm.withClassLoader`. `withClassLoader` calls `Result.SerializedException.partialFrom`, which replaces only an exception whose class the discovery class loader defined, or one whose cause it replaced (`mill/util/Jvm.scala`). A JDK exception with a JDK cause, such as a static initializer's `ExceptionInInitializerError`, arrives unchanged.

A `SerializedException`'s `getMessage` is the original's message, but only its `info` (`Result.Failure.ExceptionInfo`'s `clsName`) holds the original's class name. Where the original had no message, such as `ExceptionInInitializerError`, `toString` is only `mill.api.daemon.Result$SerializedException`, so falling back to `toString` loses both what was thrown and its cause.

Code that reads a task's failure from `executionResults.transitiveResults` must handle both `ExecResult.Failure` (read `msg`) and `ExecResult.Exception`.

For an exception:
- read the class name from `info.clsName` where the throwable is a `SerializedException`, otherwise from its class;
- read the message with `getMessage`;
- walk `getCause` for the causes.

Trim the result before writing it on one line or after a task name.
</learning>

<learning>
date: 2026-11-27
---
In Mill 1.3.1, a test module (`ScalaTests`, `JavaTests`) overrides `repositoriesTask` to return its outer module's `repositoriesTask` (`mill.javalib.JavaModule`, the `JavaTests` trait). A `repositories` override inside `object test` is therefore ignored: the test module's resolution never tries that repository, and Coursier's error lists only the outer module's repositories.

Declare extra repositories, such as a fixture's local `file://` Maven repository, on the outer module. The test module then resolves with them.
</learning>

<learning>
date: 2026-11-27
---
To read which version of a library a Mill module's dependencies resolve to, without downloading jars, read `retainedVersions` on the `coursier.core.Resolution` that `millResolver().resolution` returns for the module's `coursierDependencyTask()`. It is a `Map[coursier.core.Module, coursier.version.Version]` (Coursier 2.1.26). Compare `module.organization.value`, `module.name.value` (the artifact name with its Scala suffix, such as `_3`) and `version.repr`.

The root dependency is the module's own Coursier project, so the result also holds the libraries the module gets through its `moduleDeps`, served from Mill's internal repositories. You need not walk `moduleDeps` yourself.
</learning>

<learning>
date: 2026-11-27
---
Under Mill's `testForked` with `testParallelism`, when forked workers outnumber cores, splitting the longest test classes shortens the run far less than per-test times predict. More classes keep every worker busy for longer, so CPU contention rises and most other classes slow down. The critical path moves to another class rather than shrinking.

For example, with 16 workers on 8 cores, splitting the two longest integration test classes into ten cut a 2388 s run by 170 s, not the predicted 550 s. The next-longest class slowed from 1628 s to 2188 s and became the critical path.

Before splitting test classes to shorten a run, compare the worker count with the core count. Where workers outnumber cores, expect a small gain. Measure the run before and after; do not predict from per-test times taken on a less loaded run.
</learning>

<learning>
date: 2026-11-28
---
In Mill 1.3.1, a task evaluates every task its body calls, in parallel, before the body runs. An override such as `def compile: T[CompilationResult] = Task { awaitMarker(); super.compile() }` therefore does not delay the compile: `super.compile` runs while `awaitMarker` is still waiting, and only the override's own body waits.

To make a build's work start only after a condition, such as a marker file another process writes, put the wait upstream of that work. For a compile, wait in a task that feeds the compiler, as in `def allSourceFiles: T[Seq[PathRef]] = Task { awaitMarker(); super.allSourceFiles() }`.

Declare the wait as a `Task.Input`. Mill evaluates an input on every run, so the wait still happens where the downstream task is cached, such as on a test fixture build that several scenarios reuse.

A `Task.Input` with no upstream task starts as soon as the build starts evaluating tasks, not when the task that depends on it is reached. A timeout inside the wait therefore also covers every other module's dependency resolution and cold compile running at the same time. In a full parallel integration run (16 workers on 8 cores), these took about 140 s, and a 120 s wait timed out before the waited-for test had started. Size the timeout for a cold build under a full parallel run, or start the clock from a later condition.
</learning>

<learning>
date: 2027-01-01
---
This repository's full plugin run, `mill.bat --no-daemon plugin.test.testForked + plugin.millTest.testForked + plugin.integration.testForked` in `mill-plugin/`, runs the three modules at the same time, and each module's own tests in parallel. The following failures are then intermittent, and occur even if the change does not affect the tests that fail:

- `EventLogReaderSpec` "the event log file never opens" and `ScalaTestWorkerSpec` "its event log file never becomes readable" exceed their 5 s limit when the three modules run together. Each test makes up to 500 attempts to open a file, with a sleep between attempts, so it takes longer as the load increases.
- `MillBspServerSpec` "The server gives core.test's JVM test environment the same with the plugin as without it" can fail when other `plugin.integration` scenarios run at the same time. It passes when it runs alone. Mill 1.3.1's BSP server answers `buildTarget/jvmTestEnvironment` with `java.nio.channels.OverlappingFileLockException`.
- Any `plugin.integration` scenario can fail while its fixture build compiles, with `java.lang.Exception: server launch failed (timeout was 10000ms)` from `mill.client.ServerLauncher`. Mill's daemon or its Zinc worker did not start within 10 s, so `scalatest/test` had not run yet.
- A `plugin.integration` scenario that uses Mill's daemon can fail while its fixture build compiles, with `Mill server process already present (timeout was 100ms)` from `mill.server.Server.tryLockBlock`, although no other daemon is present. The likely cause is a collision that a comment in `tryLockBlock` describes. While Mill 1.3.1's client waits for a new daemon to take its lock, the client probes that lock about once a millisecond, and a probe holds the lock for a moment. The daemon tries to take the lock for only 100 ms. `scalatest/test` had not run yet.

For test evidence that every plugin test passes, run the three modules as three commands, one after the other. This does not prevent the `MillBspServerSpec` failure or the two failures to start a server.

If a run has only these failures, run the following again before you treat the change as broken, and report both runs as test evidence:

- `EventLogReaderSpec` or `ScalaTestWorkerSpec`: only the module that failed.
- A server launch that timed out, or a daemon that could not take its lock: the whole of `plugin.integration`.
- `MillBspServerSpec`: only that spec, not the whole of `plugin.integration`, as `mill.bat --no-daemon plugin.integration.testOnly org.scalatest.mill.MillBspServerSpec`.

Treat any other failure, in these specs or elsewhere, as a real one.
</learning>

<learning>
date: 2026-12-02
---
In Mill 1.3.1 a task cannot detect a failed write to its console. `Task.log.streams.out` is a `PrintStream` over a `LineBufferingOutputStream`, which hands each line to the prompt logger. The prompt logger writes it to a second, inner `PrintStream` that a separate pumper thread drains to the real console (`mill/internal/PrefixLogger.scala`, `mill/internal/PromptLogger.scala`, `mill/internal/BspLogger.scala`). An I/O failure stops at the inner stream: the task's stream neither throws nor sets `checkError()`.

So do not design error handling for a failed console write in a plugin; an exception from code that writes to the task's stdout is a defect. Put anything that must survive such a defect, such as report files, before the console write. A unit test that puts a `PrintStream` over a failing `OutputStream` does not model Mill's stream.
</learning>

<learning>
date: 2026-12-04
---
In Mill 1.3.1, a logger passed to a nested `Evaluator.execute` receives each task's console output through its prompt's `logPrefixedLine(key, bytes, ...)`, and the calls do not map one to one onto lines:

- One call can carry several `\n`-terminated lines. A Zinc compile error arrived as one call holding six lines. Split each call's bytes on line breaks; never treat a call as one line.
- On Windows, a line the task writes to `System.out` or `System.err` arrives ending in `\r\n`; a line written through `Task.log` ends in `\n`. Strip a trailing `\r` before comparing or re-prefixing a line.
- Mill's own `[error] <task label> task failed` line arrives through `logPrefixedLine` under the failing task's key, after `setPromptLine` and before `removePromptLine` for that key. With colour on, `error` is wrapped in ANSI escapes, so match it with the escapes removed.

A recording logger that assumes one line per call, `\n` endings, or that Mill's failure line comes from elsewhere will mis-split, mis-match or misattribute that output.
</learning>

<learning>
date: 2026-12-04
---
To observe Mill internals, such as which logger calls a nested evaluation makes, from inside a real build rather than from reading Mill's source: add a probe class in package `mill.scalatest` to the plugin, publish the plugin to `~/.ivy2/local` under a throwaway version such as `3.2.20-probeNNN`, and point a scratch build at that version. Under Mill 1.3.1 the class loads through `mill.api.daemon.MillURLClassLoader`, like the rest of the plugin.

Delete the throwaway version's folder from `~/.ivy2/local` afterwards, so no later build resolves it.
</learning>

<learning>
date: 2026-12-27
---
Mill 1.3.1 passes Zinc a module's `compileClasspath` followed by the module's own `classes` folder (`mill.javalib.zinc.ZincWorker.compileInternal`), and Scala 3 uses the first class that it finds with a given name. If a module declares a class or object with the same fully qualified name as one in a dependency, the class that a reference resolves to therefore depends on which files are compiled:

- If the file that declares the class is compiled too, as in a clean build, the reference resolves to the module's own class.
- If an incremental compile includes the file that contains the reference but not the file that declares the class, the reference resolves to the dependency's class.

Correct code can then fail to compile after an unrelated edit, with an error that describes the dependency's class. For example, a reference to a Scala `object` that shares its name with a Java class in a Mill jar failed with `Java defined class <name> is not a value`.

If a compile error contradicts the source that it names, check if a dependency declares the same fully qualified name. If one does, do not change the code to fix the error. Run `mill clean <module>.compile`, then compile again. Do not give a class the same name as a dependency's class unless it must replace that class.
</learning>

<learning>
date: 2026-12-30
---
If a module does not compile, Mill does not run `<module>.testForked` or `<module>.testOnly`. The results of the module's last test run stay in `out/<module>/`: `testForked.json`, and `test-report.xml` in the task's `.dest` folder. After a compile failure, these old results can be mistaken for a pass of the new code.

Check the command's exit code before reading its results from `out/`.
</learning>

<learning>
date: 2027-01-01
---
A test that checks if code compiles, such as ScalaTest's `assertTypeError("…")`, can pass on an old result. The compiler checks the code in the string while it compiles the test, but Zinc does not see the names in the string. If the test file names an API only inside such strings, Mill does not compile the file again when only that API changes, and the test gives the result for the API as it was.

Run `mill clean <test module>.compile` before relying on such a test after a change to the API that it checks.
</learning>
