# Contributing to this fork

This fork of ScalaTest keeps test output readable, by people and by tools, on parallel and multi-module runs. It adds a consolidation library, which brings the output of every module and worker in a test run into one place, and a Mill plugin, whose command `scalatest/test` runs the tests of one or more modules.

For work on the Mill plugin, [mill-plugin/CONTRIBUTING.md](mill-plugin/CONTRIBUTING.md) describes how to publish and test it.

## Testing

The repository has two builds:

- the sbt build at the repository root, which builds the fork and the consolidation library;
- the Mill build in `mill-plugin/`, which builds the plugin.

### Prerequisites

- JDK 21. CI uses Temurin.
- sbt. The build sets sbt 1.11.0 in `project/build.properties`.
- Node.js, for the Scala.js tests. CI uses Node.js 20.
- clang, to link the Scala Native tests. On Windows, set `LLVM_BIN` to the `bin` folder of an LLVM release for `x86_64-pc-windows-msvc`.

### The sbt build

Run these at the repository root. On Windows, run `sbt.bat`.

The consolidation library's tests:

```
sbt scalatestConsolidation/test
```

These tests also check `mill-plugin/consolidated.schema.json`, `mill-plugin/JSON.md` and `mill-plugin/README.md`.

The Dotty test suites, on the JVM, Scala.js and Scala Native:

```
sbt scalacticTestDotty/test scalatestTestDotty/test
sbt scalacticTestDottyJS/test scalatestTestDottyJS/test
sbt scalacticTestDottyNative/test scalatestTestDottyNative/test
```

The compatibility suites, which check the fork against ScalaTest 3.2.20, on the JVM, Scala.js and Scala Native:

```
sbt scalatestCompatibilityTestDotty/test
sbt scalatestCompatibilityTestDottyJS/test
sbt scalatestCompatibilityTestDottyNative/test
```

### The Mill plugin build

[mill-plugin/CONTRIBUTING.md § Testing the plugin](mill-plugin/CONTRIBUTING.md#testing-the-plugin) describes the plugin's tests and how to run them. They need the fork and the library published first.

### Every test

`test-all.sh` and `test-all.ps1` run the tests of both builds, one sbt or Mill session at a time:

```
./test-all.sh [--compat] [path-to-sbt]
.\test-all.ps1 [--compat] [path-to-sbt]
```

- `--compat` also runs the compatibility suites.
- Each script also:
  - checks binary compatibility with MiMa;
  - checks that the library does not depend on Mill;
  - checks that the plugin's fork version matches the release version;
  - publishes the fork and the library before the plugin's tests.
- A failing stage does not stop the stages after it, except that a failed publish skips the plugin's tests. Each stage writes a log to `test-all-logs/`, and `test-all-logs/summary.txt` lists each stage's exit code.

## Test tags

Only the Mill plugin's tests carry this fork's tags today. In the sbt build, only the compatibility suites `UpstreamCompatibilitySpec` and `PlatformCompatibilitySpec` carry a tag: ScalaTest's built-in `org.scalatest.tags.Slow`.

The area tags and `Core` are in `org.scalatest.mill.tags`, in `mill-plugin/plugin/integration/src/`. Every scenario in `plugin.integration` carries the tag of each area it tests. A Java annotation tags a whole suite; `AreaTag` or `CoreTag` tags one scenario.

| Tag | Scenarios it marks |
|---|---|
| `Arguments` | The failure of `scalatest/test` when a module's `testArgsDefault` has an argument that ScalaTest does not recognise, and what suite matchers, test matchers and other filter arguments run, including filter arguments that match no test. |
| `Modules` | Resolving module selectors, checking that each selected module can run, a module's failures (a failed dependency, a failed compile or a failed earlier goal), and what `--halt-on-failure` does after a failure. |
| `Workers` | Laying out fork groups, starting workers, the environment each worker receives, and what happens when a worker exits or halts after a failure. |
| `Capture` | Capturing task and worker output and attaching it to the root of the consolidated output or to a module, and the output left on Mill's console. |
| `HumanReadable` | The human-readable output on stdout and in `-fH` files, and the progress output in `-fP` and `-fPt` files. |
| `Json` | The JSON output in `-fJ` files. |
| `MillCoexistence` | The plugin alongside Mill: adding it in the build header, Mill's own test tasks and BSP server working as before, and test modules on other Scala versions. |
| `ConsolidatedTest` | [`ConsolidatedTest` modules](mill-plugin/README.md#consolidatedtest-modules) and the [argument value](mill-plugin/README.md#the-argument-value). |
| `Core` | The core set: end-to-end smoke tests of `scalatest/test`, and the check that every scenario has an area tag. |

The core set holds:

- three scenarios that run `scalatest/test` end to end:
  - `JsonOutputRootSpec`: one run of one suite, as the JSON output gives it;
  - `EveryWorkerSpec`: the workers of five modules with different fork groups and test parallelism;
  - `EverySelectedModuleRunsSpec`: one module's test fails and another module does not compile;
- `EveryScenarioHasAnAreaTagSpec`, which fails when a scenario carries no area tag.

`FilesystemTest`, in `org.scalatest.mill.filesystem`, marks the contract tests in `plugin.test` that write real files. It is not an area tag.

[mill-plugin/CONTRIBUTING.md](mill-plugin/CONTRIBUTING.md) gives the commands that run the plugin's tests by tag, in § Test tags and § Running one area's tests.
