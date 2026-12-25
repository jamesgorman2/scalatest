# Roadmap

## 1. Test tags across both builds

Every test in the sbt library build and the Mill plugin build carries tags along three axes, so that an agent can run the smallest set of tests that proves its change. Today only the plugin's integration tests have area tags. A change to the library or the event-log format falls back to running every test, and only the two compatibility suites, `UpstreamCompatibilitySpec` and `PlatformCompatibilitySpec`, are marked `Slow`.

- **Kind**, exactly one per test, named after the terms in `edc-bestpractice/general/testing.md` § Terms:
  - `Programmer`: an in-process test that is not the test of an acceptance criterion;
  - `Acceptance`: an acceptance criterion bound in process;
  - `OutOfProcess`: a test that forks a JVM or runs a nested Mill.
- **Speed**: `Slow`, on a test that takes 5 s or more when run alone. It is measured, not derived from the kind: some out-of-process tests take under 0.3 s.
- **Theme**, one or more per test, from the domain terms in `.docs/ubiquitous-language.md`:
  - the plugin's existing area tags: `Arguments`, `Modules`, `Workers`, `Capture`, `HumanReadable`, `Json`, `MillCoexistence` and `ConsolidatedTest`;
  - new: `EventLog`, `Consolidation` and `Compatibility`.

  An agent that changes the argument handling runs every `Arguments` test across all modules.

`Core` stays as the smoke set, and `FilesystemTest` stays as a resource tag.

Already known:
- The root `CONTRIBUTING.md` § Test tags says what each tag means.
- The two builds cannot share a jar: the library is published, and the plugin cannot depend on sbt's test code. They can share the tag definitions as a source folder, as both builds already add shared source folders. The folder sits outside `dotty/`, so that changing a tag does not force a republish.
- A tag on a class is a runtime-retained Java annotation, and a tag on one test is a Scala `Tag` of the same name. The Scala.js and Native compatibility sources can use only the Scala `Tag`.
- Each module gets a guard test, generalised from the plugin's `EveryScenarioHasAnAreaTagSpec`. It fails when:
  - a test lacks exactly one kind or any theme;
  - a kind appears in a module where it cannot run;
  - a suite style does not match its kind;
  - `Slow` is missing in `plugin.integration`;
  - `Slow` appears in `scalatestTestDotty`, whose default `-l Slow` would hide the test.
- In-process modules take 20–30 s each, so an agent runs them whole and narrows by theme only in `plugin.integration`, the compatibility suites and `scalatestTestDotty`.
- About 200 suites need tags. Each module can be migrated on its own, with its guard turned on in the same change.
- Open questions, each with a recommendation:
  - **Which `Slow` tag:** ScalaTest's built-in `org.scalatest.tags.Slow`.
  - **Upstream ScalaTest suites:** tag only those relevant to a theme.
  - **Where the tag sources and the map from files to themes live:** a folder at the repository root, with the map in one document that `CLAUDE.md` § Testing points to.

## Deferred

- consolidated HTML
- quiet (no reporting, suppress stdout/stderr only, success only , etc TBD)
- short stack traces
- single line vs formatted json