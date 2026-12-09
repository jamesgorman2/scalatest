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

- `plugin.test` holds the in-process tests and the contract tests that write real files. Some in-process tests run the test command over test doubles of Mill.
  - It compiles against `mill-libs`, as the plugin does. A test can therefore call the `String` overload of a method whose `inline` overloads take a Mill or os-lib type.
  - Its run-time classpath has no os-lib, and from Mill only `mill-core-api-daemon`, `mill-core-constants` and `mill-moduledefs`. A test of a class that uses any other Mill or os-lib type compiles, then fails at run time.
- `plugin.millTest` holds the in-process tests that need Mill and os-lib at run time. Its classpath also has Mill's `mill-core-internal`. It cannot use `plugin.test`'s test helpers. It tests:
  - the classes in `mill.scalatest`;
  - `TestCommand`'s binding of the test command's own streams;
  - the methods of the [argument value](README.md#the-argument-value) that take an os-lib path or a Mill test module.
- `plugin/testSteps/src/` holds the step definitions, one file per domain concept, and the driver traits and test helpers that `plugin.test` and `plugin.millTest` share. It names no Mill type, because `plugin.test` runs it without most Mill classes. `plugin.integration` also compiles its `GherkinKeywords.scala`.
- `plugin.integration` runs Mill 1.3.1 on each fixture build under `plugin/integration/resources/`. It publishes the plugin to its own test repository, so it needs no `plugin.publishLocal`.

## Test tags

The tags are in `org.scalatest.mill.tags`. Every integration scenario carries the tag of each area it tests. A Java annotation tags a whole suite; `AreaTag` or `CoreTag` tags one scenario.

| Tag | Scenarios it marks |
|---|---|
| `Arguments` | Refusing a module's `testArgsDefault` when ScalaTest does not accept it, and class globs that match no test in a module. |
| `Modules` | Resolving module selectors, checking that each selected module can run, and a module's failures: a failed dependency, a failed compile or a failed earlier goal. |
| `Workers` | Laying out fork groups, starting workers, the environment each worker receives, and what happens when a worker exits. |
| `Capture` | Capturing task and worker output and attaching it to the root of the consolidated output or to a module, and the output left on Mill's console. |
| `HumanReadable` | The human-readable output on stdout and in `-fH` files. |
| `Json` | The JSON output in `-fJ` files. |
| `MillCoexistence` | The plugin alongside Mill: adding it in the build header, Mill's own test tasks and BSP server working as before, and test modules on other Scala versions. |
| `Shortcuts` | Test command shortcuts and the [argument value](README.md#the-argument-value). |
| `Core` | The core set: smoke tests of the whole test command, and the check that every scenario has an area tag. |

The core set holds:

- three scenarios that run the test command end to end:
  - `JsonOutputRootSpec`: one run of one suite, as the JSON output gives it;
  - `EveryWorkerSpec`: the workers of five modules with different fork groups and test parallelism;
  - `EverySelectedModuleRunsSpec`: one module's test fails and another module does not compile;
- `EveryScenarioHasAnAreaTagSpec`, which fails when a scenario carries no area tag.

The contract tests in `plugin.test` that write real files carry the `FilesystemTest` tag from `org.scalatest.mill.filesystem`, which is not an area tag. To leave them out, pass `-l`; to run only them, pass `-n`:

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
  - types and members that the whole test command passes through;
  - the integration test helpers every area shares;
  - the tags themselves;
  - the Mill version and the plugin's test modules in `build.mill`;
  - the event-log format;
  - the JSON output's keys or shape;
  - how the human-readable output is rendered.

[`.docs/mill-plugin-test-map.md`](../.docs/mill-plugin-test-map.md) maps each source file to the tags its change needs, and lists the changes that need every test.
