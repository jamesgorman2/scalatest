## Project overview

This is a fork of `ScalaTest` that that keeps test output readable, by people and by tools, on parallel and multi-module runs. 

## Skills to use

- `roadmap` - Creating, updating and reading a project or epic's roadmap, starting, completing or abandoning work on an epic or feature, breaking an epic into features, or promoting a feature to an epic.
- `design-loop` - discovering and designing work, at both epic and feature altitude
- `build-loop` - planning and implementing features after they have been designed
- `search-best-practices-and-learnings` - when writing a technical design, or writing, testing or reviewing code. **After you have understood the problem, but before you act.** Do not use this for documentation, general architecture, or system design.
- `codegraph` - before exploring, navigating, reviewing, or planning edits in code

### Document amendments

Edit documents in place. A document states only what is true now; git carries the amendment history.

Do not record amendment history inside the document: no dated
`> Corrected <date> during <scope>` restatements, no `SUPERSEDED:` / `AMENDED:`
markers, no ordinal amendment paragraphs. Delete the claim a change supersedes
and write the new one in its place.

A correction must reach every field that carries a claim — title, summary and
headers as well as body prose. A stale title reads as a live claim, and a stale
summary stops the document being found.

## Persisting durable knowledge

Do not use the auto-memory system on this project. Memory files live outside
the repo, are not visible to the user, and accumulate as garbage.

## Quoting shell commands

- Single-quote an argument holding `*` or `{`: `'package.Prefix*'`.
- On GitBash,
  - quote an argument containing spaces as `'"…"'`: `-z '"AC-007 An expected"'`.
  - always write `^` as `^^^^`.
  - always write `!` as `"\!"`. You must escape and you double quotes.

## Running bash

Always run in the foreground to avoid idle/timeout issues.

## Testing

`CONTRIBUTING.md` § Testing gives the commands that run the sbt build's tests, and § Test tags says what each tag means.

### Running tests in a task

The full integration tests take a long time. Only run the tests required to prove your task is successful. 

### Testing everything

- Powershell - `test-all.ps1`
- Bash - `test-all.sh`

Pass `--compat` to either script to also run the Dotty compatibility test suites.

This should be run in the foreground.

Before any plugin test, republish the fork and the library if `mill-plugin/CONTRIBUTING.md` § When to republish, and which tests to run requires it. Then:

- For a change to one area of the plugin, run the tests in `mill-plugin/CONTRIBUTING.md` § Running one area's tests.
- `.docs/mill-plugin-test-map.md` gives the tags each source file's change needs. Its § Changes that need every test lists the changes, in the plugin or outside it, that need every plugin test.

Run the library's tests, `sbt scalatestConsolidation/test`, for a change to any of:

- `dotty/consolidation/`
- the compatibility fixture's suites, `dotty/compatibility-test/src/fixture/`
- `mill-plugin/consolidated.schema.json`, `mill-plugin/JSON.md` or `mill-plugin/README.md`

### Where a test is bound

- A test of data tests the `Consolidation` object.
- A test of output tests the writer.
- A test of `-o` or another output writes to a string buffer, not a file. Only tests of writing the file itself write a real file: writing to a file is slow, tests nothing more, and wears the disk.

### BDD Gherkins

`GherkinSpec` is not currently available for this repo, so use `AnyFeatureSpec` with `GivenWhenThen` instead.

- Mix in the test module's `GherkinKeywords` for the keywords `GivenWhenThen` lacks: write a Rule as `Rule("…") { … }` around its scenarios, and a `But` step as `But("…")`.
- Do not carry a Feature or Rule description into the test, in `info` or otherwise. The test checks only its steps.
- Use `info` only for what the test output needs. Never use it for a comment or a step.
- Where a description states something no title or step says, write it as a plain comment only if it meets the bar for comments.
