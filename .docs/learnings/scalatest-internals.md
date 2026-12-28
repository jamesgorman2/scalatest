---
kind: scalatest-internals
description: Where upstream ScalaTest 3.2.20's styles, runners and reporters behave otherwise than their names suggest. Read before relying on how ScalaTest registers, runs, orders or reports tests, changing its style traits, or refactoring code a stack-trace test covers.
---

<learning>
date: 2026-11-14
---
ScalaTest 3.2.20 ships no `AsyncPropSpec` or `FixtureAsyncPropSpec`. Their sources, and those of their `Like` traits, are in `jvm/propspec/src/main/scala/org/scalatest/propspec/`, but each file is one block comment, opening at `/*package org.scalatest.propspec`.

A search for `trait AsyncPropSpecLike` or `class AsyncPropSpec` therefore finds text that is never compiled, and code added inside it has no effect.

The PropSpec styles that ship are `AnyPropSpec` and `FixtureAnyPropSpec`. Before relying on a style, check that its source file is not commented out, or that its class is in the published jar.
</learning>

<learning>
date: 2026-11-14
---
`org.scalatest.tools.Framework` given a `TaskDef` that is explicitly specified, with a `SuiteSelector`, runs none of the tests of the suites that the task's suite nests. Its filter then requires `Suite.SELECTED_TAG` and gives that tag to the task's own suite ID alone. Each nested suite still starts and completes, with no test.

A `TaskDef` that is not explicitly specified keeps the nested suites' tests, but `Framework` returns a task for it only where the class is discoverable, so not for a class annotated `@DoNotDiscover`.

To run a suite by name with its nested suites' tests, either:

- give the `TaskDef` a `NestedSuiteSelector` holding each nested suite's suite ID, beside its `SuiteSelector`; or
- use `Runner.run` with `-s <class>`, whose filter requires no selected tag.
</learning>

<learning>
date: 2026-11-14
---
`Suite.formatterForSuiteStarting` reads the suite's `testNames`. `Framework`'s `runSuite`, `SuiteRunner.run` and `Suite.runNestedSuites` each call it to build a suite's `SuiteStarting`, so that call, not the suite's `run`, is the first to register a suite that registers on first use: a `RefSpec`, `PathAnyFunSpec` or `PathAnyFreeSpec`.

Where that registration throws, no `SuiteAborted` names the suite itself:

- under `Framework`, a top-level suite's task throws the exception to the build tool, since `runSuite` calls the formatter outside its `try`;
- a nested suite's exception leaves its outer suite's `run`, and the outer suite is reported with `SuiteAborted`;
- under `Runner.run`, the `expectedTestCount` sum before `RunStarting` throws first, and the run ends with `RunAborted`.

Such a suite marks itself registered before it registers, so only the first call throws. A later call finds part of the tests registered and throws nothing.
</learning>

<learning>
date: 2026-12-26
---
`Runner.run` never returns if a stop is requested before it has started every suite. After the stop, `SuiteRunner.run` does not start its suite and does not complete that suite's `ScalaTestStatefulStatus`. `Runner` waits for that status: in `status.waitUntilCompleted()` when it runs suites one after another, and on the `CompositeStatus` of all suites under `-P`.

This happens only in these cases:

- The emitter is off.
- The emitter is on, but the thread that runs or distributes the suite or test has no invocation context, which is the emitter's record of the node that the thread's code runs in. These threads have none:
  - `Runner`'s own thread;
  - a thread that a test or suite starts itself;
  - a thread that runs a `DiscoverySuite`. `Runner` makes one for each `-w` and `-m`, or one for the whole runpath if the command line has none of `-w`, `-m`, `-s`, `-j`, `-b`, `-A`, `-t` and `-z`. `Runner` clears the context for a `DiscoverySuite`, so under `-P` the suites that the `DiscoverySuite` distributes have none either.

Otherwise `SuiteRunner.run` completes the status. `ConcurrentDistributor` passes the context of the distributing thread to the pool's thread. If a suite's run has an invocation context, the status of each test or nested suite that it distributes is therefore completed.

A run of one suite that requests a stop does return, with `RunStopped`. The exception is a suite that distributes tests or nested suites, if the stop leaves the status of one of them incomplete. To test what happens to a suite that does not start after a stop, call `SuiteRunner` or `ConcurrentDistributor` directly with a `Stopper` that already has a stop request.
</learning>

<learning>
date: 2026-11-14
---
In ScalaTest 3.2.20's Scala 3 artifacts, a style trait's inline registration methods, such as `AnyWordSpecLike`'s `which`, `that` and `in`, expand in the user's suite to calls of public accessors of the trait's private members, named `<trait's full name with $ for .>$$inline$<member>`: `org$scalatest$wordspec$AnyWordSpecLike$$inline$registerBranch`.

A suite compiled against 3.2.20 therefore links to those private members' 3.2.20 signatures, and passes them arguments that 3.2.20's expansion built, such as a scope's text already joined to `which`.

- Keep the signature of every private member such an accessor forwards to, and keep a quoted reference to it in the trait's inline methods.
- A change to what an inline method passes reaches only suites compiled against the changed trait. A change inside the private member's body reaches both.

List a trait's accessors with `javap -p` on the 3.2.20 jar and on the rebuilt classes, and compare the lines holding `inline$`.
</learning>

<learning>
date: 2026-11-14
---
Under `org.scalatest.tools.Framework`, a run's reporters do not receive a suite's events in the order the suites send them. `Framework` reports through a `SuiteSortingReporter`, which holds a nested suite's events back until the suite that nests it has completed:

- a suite nesting two suites is reported as `SuiteStarting` and `SuiteCompleted` of the outer suite, then each nested suite's events in turn;
- one instance nested twice, whose two runs share a suite ID, is reported as `SuiteStarting`, its tests, `SuiteStarting`, its tests, `SuiteCompleted`, `SuiteCompleted`.

`Runner.run` without `-P` reports in the order sent. Take an expected order of reported events under `Framework` from a run on 3.2.20, never from the order the code sends them in.
</learning>

<learning>
date: 2026-11-14
---
`Runner.run` renames the thread it is called on to `ScalaTest-run` until it returns. It constructs the suites it discovers on that thread, in `DiscoverySuite`'s constructor, after the rename.

Code that must recognise the thread of a run, such as a sample suite whose constructor behaves differently under one test, cannot rely on a name the caller gave the thread. The thread's group is unchanged: start `Runner.run` on a thread of a named `ThreadGroup` and compare `Thread.currentThread.getThreadGroup.getName`.
</learning>

<learning>
date: 2026-11-14
---
For a suite with no registration tree, one that overrides `testNames` and `runTest` itself, `Suite.runTests` gives the `TestIgnored` of a test the filter ignores the location `Suite.getTopOfMethod(thisSuite, testName)`. That looks up, by reflection, a public method named as the test, and throws `IllegalArgumentException: Test not found: <name>` where the suite has none. The suite's `run` then throws, and the suite is reported with `SuiteAborted` and no `TestIgnored`.

A hand-written `Suite` whose test names are not method names cannot have an ignored test. To have one report `TestIgnored`, give it a public no-argument method of the ignored test's name.
</learning>

<learning>
date: 2026-11-14
---
In ScalaTest 3.2.20, `AsyncEngine.runTestsImpl` puts a `TestSortingReporter` over the reporter of every async suite whose tests run one after another, not only of suites mixing in `ParallelTestExecution` or `RandomTestOrder`. A scope's `ScopeClosed` is sent as soon as its tests have been started, before an asynchronous test completes, and the sorter holds it back until the test's events have passed. A reporter placed ahead of that sorter therefore receives `ScopeClosed` between a pending test's `TestStarting` and its closing event.

An async suite mixing in `OneInstancePerTest` gets no such sorter: `OneInstancePerTest.runTests` sets `runTestInNewInstance` before `runTestsImpl` runs, and `runTestsImpl` creates a sorter only where that flag is unset. Its per-test instances are run with no test sorter, so `AsyncEngine.runImpl`'s `TestSpecificReporter` branch is not reached through `OneInstancePerTest`.

To test what an async suite's reporters receive while a test is pending, give the suite an `ExecutionContext` that queues its tasks, and run them after `run` returns. The default `SerialExecutionContext` runs them before `run` returns.
</learning>

<learning>
date: 2026-11-18
---
Scalactic's `source.Position.filePathname`, and so a `StackDepthException`'s `failedCodeFilePathname`, holds the source file's path only where the environment variable `SCALACTIC_FILL_FILE_PATHNAMES` is `yes` when the calling code is compiled. Otherwise it holds the text `Please set the environment variable SCALACTIC_FILL_FILE_PATHNAMES to yes at compile time to enable this feature.`

A test that expects a pathname ending in the file's name therefore fails in a build that does not set the variable. Compare the pathname with the one the run's reporters receive, never with a path built from the file's name. Where a test must also check the path itself, check it only when the pathname is not that text, and otherwise check that it is.

sbt's incremental compiler does not track the variable: setting it and re-running recompiles nothing, so already-compiled code keeps the text. To exercise the path branch locally, set the variable and change the calling source file's content, such as by appending a comment, then restore it.
</learning>

<learning>
date: 2026-11-14
---
Under `org.scalatest.tools.Framework`, a run's reporters receive none of the test, scope or named-message events of a suite that sent no `SuiteStarting`. `Framework` reports through a `SuiteSortingReporter`, which routes those events by suite ID and drops those of a suite ID it holds no slot for. This hits:

- a suite a test creates and runs with its own `Args`, such as `new HelperSuite().run(None, args)`;
- nested suites run by a `runNestedSuites` override that sends no `SuiteStarting` for them.

A reporter placed ahead of the sorter, inside the suite's `Args`, still receives them.

Such a helper also runs none of its tests when the task selects only its outer suite: `Framework`'s filter then requires `Suite.SELECTED_TAG`, given only to the suite IDs the task's selectors name. Add a `NestedSuiteSelector` for the helper's suite ID to run them.

Take the expected reported events of such a run from 3.2.20, never from what the code sends.
</learning>

<learning>
date: 2026-11-15
---
On Scala Native, ScalaTest 3.2.20's `Framework` task waits for the suite in its synchronous `execute(eventHandler, loggers)` and rethrows what aborted it, such as an exception from `beforeAll`, to the caller. Scala Native's test bridge calls that method, so the build tool receives the exception. On Scala.js the bridge calls the `execute` that takes a continuation, which instead passes the exception to each logger's `trace`.

Code that drives `Framework` as a build tool does on these platforms must use the same `execute` the platform's bridge uses, and on Native catch what a task throws, or one aborted suite ends the run.
</learning>

<learning>
date: 2026-11-15
---
On Scala.js, a `StackTraceElement` can name its method with braces, as `{anonymous}()`, so a `J` reporter's `stackTraces` JSON holds `{` and `}` inside its strings. A pattern that skips a stack frame as `\{[^{}]*\}` then fails to match, and the frames, which differ between two links of the same code, are compared.

Match a JSON object's strings as strings, `"(?:[^"\]|\.)*"`, when skipping or blanking part of a reporter's JSON.
</learning>

<learning>
date: 2026-11-17
---
On Scala 3, ScalaTest 3.2.20's `FixtureAsyncFlatSpecLike.registerIgnoredAsyncTest` registers a test that runs, not an ignored one: its `//DOTTY-ONLY` inline body calls `registerAsyncTestImpl` rather than `registerIgnoredAsyncTestImpl` (`jvm/flatspec/src/main/scala/org/scalatest/flatspec/FixtureAsyncFlatSpecLike.scala`). The test is not tagged `org.scalatest.Ignore`, so the filter never ignores it and it reports `TestStarting` and its outcome, not `TestIgnored`. `AnyFlatSpec`, `AsyncFlatSpec` and `FixtureAnyFlatSpec` register theirs ignored.

A test that expects every FlatSpec style's `registerIgnored*Test` to give an ignored test fails for `FixtureAsyncFlatSpec` alone. Expect the 3.2.20 behaviour for that style; the fork keeps it for compatibility.
</learning>

<learning>
date: 2026-11-18
---
A reporter given to a run by class name, with `-C`, is constructed by the run: `Runner.run` constructs it before it discovers or runs any suite, and `Framework.runner` when the runner is created. A test cannot hand it an instance, so a recording reporter reaches its store through static state.

sbt runs a project's test classes in parallel in one JVM unless `Test / parallelExecution` is false, so that static store is shared by every spec that launches such a run. A run launched outside the recording's lock, or one that timed out and is still running, writes its events, such as a `DiscoverySuite`'s, into whichever recording is open. The symptom is an intermittent failure in an unrelated scenario.

Launch every run given a recording reporter while holding one lock, and have the reporter capture the store current when it is constructed, with each recording installing a fresh store rather than clearing a shared one.
</learning>

<learning>
date: 2026-11-18
---
For an error event that carries an `IndentedText` formatter, in output that is not unformatted, `StringReporter.stringsToPrintOnError` prints the event's explicit `message` on its own line only where the event's throwable is a `StackDepth` (with the failed code's file and line appended) or a `PropertyCheckFailedException`. With any other throwable, it prints no line for the message, even one that differs from the throwable's, and shows only the throwable's `<class name>: <throwable message>` line and frames. With no throwable, it prints no message line at all. Without an `IndentedText` formatter, or in unformatted output, the message goes in the first line instead, whatever the throwable. ScalaTest formats `TestFailed`, `TestCanceled` and `SuiteAborted` but sends `RunAborted` without a formatter, so a run's abort always shows its message after `*** RUN ABORTED ***`.

A `TestFailed`, `TestCanceled` or `SuiteAborted` carrying both a message and, say, a `RuntimeException` therefore loses the message in output that reproduces 3.2.20's. Write expected output from the throwable's kind, not from the event's `message`.
</learning>

<learning>
date: 2026-11-21
---
The JDK's `Throwable.printStackTrace`, which Runner uses for an exception it cannot handle, ends a cause's frames with `... N more`, where `N` counts the frames it shares with the enclosing trace. Moving code out of a Scala 3 call site into an ordinary method that takes a by-name body adds frames between the caller and that body: the helper's own, and the by-name closure's lifted body method (`…$$anonfun$N`). `N` then changes, and output compared with ScalaTest 3.2.20's no longer matches.

Where a helper wraps code that may throw into a reported trace, write it as an `inline def` with an `inline` by-name parameter (`inline body: => A`): Scala 3 expands both at the call site, so no frame is added. On Scala 2 sources, keep such code at the call site. Compare printed traces against 3.2.20's after any such extraction.
</learning>
