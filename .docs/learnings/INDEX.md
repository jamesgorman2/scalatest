# Learnings index

Each kind maps to a per-kind file in this directory.

| Kind | Description |
|---|---|
| [agent-tooling](agent-tooling.md) | How the agent's own tools, such as the Bash, PowerShell and Agent tools, behave differently from what was requested. Read before running a long command, relying on a tool's report of how long a command took, or dispatching an agent into a worktree. |
| [jvm-platform](jvm-platform.md) | How JDK APIs, Scala source text, checked-out files and files other processes hold open behave differently by operating system, especially on Windows. Read before sharing a file or stream between processes, creating a symbolic link in a test, identifying a process by its start time, comparing, searching or editing multi-line text, or reading a run's log files. |
| [jvm-libraries](jvm-libraries.md) | Where third-party JVM libraries, such as JSON parsers and schema validators, impose limits or requirements their APIs do not show. Read before adding a JVM library dependency or relying on one to check large or deeply nested input. |
| [mill-build-tooling](mill-build-tooling.md) | How Mill 1.x, its bootstrap scripts, testkit, test runners, BSP server and plugin API misbehave or constrain a build. Read before running Mill from GitBash on Windows, writing a Mill plugin or its integration tests, tuning a parallel test run or trusting its failures, driving Mill's BSP server, reading a nested evaluation's logger calls, probing Mill internals, inspecting a meta-build's classpath, trusting a test that checks if code compiles, or fixing a compile error that contradicts the source. |
| [scala-language](scala-language.md) | Where Scala 3 language features, such as opaque types, inline methods and overload resolution, behave otherwise than their rules suggest. Read before declaring an opaque type or an inline or overloaded method. |
| [sbt-build-tooling](sbt-build-tooling.md) | How sbt, its plugins, cross-builds and incremental compilation misbehave or pass silently. Read before changing the build or toolchain versions, relying on a passing check, running sbt on Windows, or adding JVM-only code to shared core sources. |
| [scalatest-internals](scalatest-internals.md) | Where upstream ScalaTest 3.2.20's styles, runners and reporters behave otherwise than their names suggest. Read before relying on how ScalaTest registers, runs, orders or reports tests, changing its style traits, or refactoring code a stack-trace test covers. |

## Curating learnings

Edit this register only after reading the `add-learning` skill, and always
follow its rules.
