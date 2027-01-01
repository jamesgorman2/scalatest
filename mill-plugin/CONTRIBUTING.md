# Contributing to ScalaTest's Mill plugin

This guide is for people who change the plugin. [README.md](README.md) describes how to use it.

## Publishing

Every artifact is published only to the local Ivy repository, `~/.ivy2/local`. Publish in this order.

1. At the repository root, publish the fork and the consolidation library with sbt:

   ```
   sbt scalatestCompatible/publishLocal scalacticDotty/publishLocal scalatestDotty/publishLocal
   ```

   On Windows, run `sbt.bat`. `scalatestDotty` publishes core, the style artifacts and the consolidation library. The sbt build publishes no Scala 2 artifacts.

2. In `mill-plugin/`, publish the plugin with its Mill build:

   ```
   ./mill --no-daemon plugin.publishLocal
   ```

   On Windows, replace `./mill` with `./mill.bat` in GitBash, `.\mill.bat` in PowerShell, or `mill.bat` in cmd. This applies to every `./mill` command below.

   The bootstrap scripts run Mill 1.3.1, as pinned in `mill-plugin/.mill-version`.

## Testing the plugin

Publish the fork and the library first, as in step 1 of [Publishing](#publishing). Then, in `mill-plugin/`, run every test:

```
./mill --no-daemon plugin.test.testForked + plugin.millTest.testForked + plugin.integration.testForked
```

- `plugin.test` has the in-process tests that need no Mill class at run time beyond those below, and the contract tests that write real files.
  - It compiles against `mill-libs`, as the plugin does. A test can therefore call the `String` overload of a method whose `inline` overloads take a Mill or os-lib type.
  - Its run-time classpath has os-lib, at the version Mill uses, but from Mill only `mill-core-api-daemon`, `mill-core-constants` and `mill-moduledefs`. A test of a class that uses any other Mill type compiles, then fails at run time.
- `plugin.millTest` has the tests that call the plugin in the test's own process and need Mill at run time. Many of them start test workers, each in a JVM of its own. Its classpath also has Mill's `mill-core-internal` and `mill-testkit`. It cannot use `plugin.test`'s own test helpers. Its step definitions are in one file per domain concept. It tests:
  - the whole of `scalatest/test`, run by `mill-testkit`'s evaluator over a sample build;
  - `scalatest/test`, run over `InMemoryBuild`, an in-memory build of several modules. Each test sets the order in which the checks, the modules' tests and the test workers run;
  - the classes in `mill.scalatest`;
  - the plugin's other classes that use Mill's classes at run time, such as `OutputCapture`, `MillModuleResolver` and `WorkerProvider`;
  - the methods of the [argument value](README.md#the-argument-value) that take an os-lib path or a Mill test module.
- `plugin/testSteps/src/` has the test helpers that `plugin.test` and `plugin.millTest` share. It names no Mill type, because `plugin.test` runs it without most Mill classes. `plugin.integration` also compiles its `GherkinKeywords.scala` and `BackgroundSteps.scala`.
- `plugin.integration` runs Mill 1.3.1 on each fixture build under `plugin/integration/resources/`. It publishes the plugin to its own test repository, so it needs no `plugin.publishLocal`.

No automated test uses a real terminal. After a change to `LivePrompt` or `ProgressLineLogger`, or to the Mill version, check the [progress line](README.md#progress-output) by hand, in Windows Terminal and in a Linux terminal:

1. [Publish](#publishing) the fork, the library and the plugin on that system.
2. Take a build that uses the plugin and the same Mill version, and whose tests take more than 20 seconds, so that the file in step 3 gets several counts lines. In it, run `mill scalatest/test __.test` and then `mill --ticker true scalatest/test __.test`, both without `--no-daemon`.
   - While the tests run, the progress line starts with `scalatest]` and changes in place. Mill's header and its lines for tasks still show.
   - At the end, nothing of the progress line is left on the screen or in the scrollback.
3. In one of the terminals, run the first command again with stdout sent to a file. The file has `Discovering Suites to run...`, then counts lines, each on a line of its own, then the human-readable output. It has no part of a redrawn line.

## Test tags

[CONTRIBUTING.md § Test tags](../CONTRIBUTING.md#test-tags), at the repository root, says what each tag means.

To leave out the `plugin.test` tests tagged `FilesystemTest`, pass `-l`; to run only them, pass `-n`:

```
./mill --no-daemon plugin.test.testForked -l org.scalatest.mill.filesystem.FilesystemTest
./mill --no-daemon plugin.test.testForked -n org.scalatest.mill.filesystem.FilesystemTest
```

## Running one area's tests

For a change to one area, run `plugin.test`, `plugin.millTest`, the core set and that area's tag. Each `-n` adds a tag's scenarios to the run. For example, for a change to the `Workers` area:

```
./mill --no-daemon plugin.test.testForked + plugin.millTest.testForked + plugin.integration.testForked -n org.scalatest.mill.tags.Core -n org.scalatest.mill.tags.Workers
```

The core set alone:

```
./mill --no-daemon plugin.integration.testForked -n org.scalatest.mill.tags.Core
```

`test-all.sh`, `test-all.ps1` and CI run every scenario.

## When to republish, and which tests to run

- **Republish** the fork and the library, as in step 1 of [Publishing](#publishing), before any plugin test when you change `build.sbt` or anything under `dotty/`, `jvm/`, `project/` or `scalatest-doc/`. The plugin and the fixture builds take them from `~/.ivy2/local`, so without this step they test the old versions.
- **Run the library's tests**, `sbt scalatestConsolidation/test`, for a change to:
  - `dotty/consolidation/`;
  - the compatibility fixture's suites in `dotty/compatibility-test/src/fixture/`;
  - `consolidated.schema.json`, `JSON.md` or `README.md`, which the library's tests check and no integration scenario reads.
- **Run every test** when a change reaches more than one area, such as a change to:
  - types and members that every evaluation of `scalatest/test` passes through;
  - the integration test helpers every area shares;
  - the tags themselves;
  - the Mill version and the plugin's test modules in `build.mill`;
  - the event-log format;
  - the JSON output's keys or shape;
  - how the human-readable output is rendered.

[`.docs/mill-plugin-test-map.md`](../.docs/mill-plugin-test-map.md) maps each source file to the tags its change needs, and lists the changes that need every test.
