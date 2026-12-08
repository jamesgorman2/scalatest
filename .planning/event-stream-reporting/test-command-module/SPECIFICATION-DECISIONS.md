# Decisions: a module that sets a test command's arguments

Decisions behind `SPECIFICATION.md`, oldest first.

## A build gives a test command shortcut its arguments as one typed value, whose field for each kind of argument holds typed values, not strings in the test command's syntax.

**Alternatives**

- One `Seq[String]` in the test command's syntax leaves the build to place each `--` that separates class globs from framework arguments.
- A typed value whose fields hold strings in the test command's syntax, such as `-n samples.Slow`, shows a mistaken value only when the shortcut runs.

**Reasoning** A test command shortcut's arguments are the build author's API. Typed values name what each value is. Wherever a type can express the test command's rule, typed values also let the build's compilation reject a value that the test command would refuse.

**Costs** Each flag, output letter, formatting or filtering character, or kind of argument that a later feature adds to the test command, such as `--halt-on-failure`, needs a type before a test command shortcut can set it. The conversion from the typed value to the test command's arguments states the test command's syntax a second time, so it must change whenever that syntax changes.

**Settled by**

- [A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/431).
- [Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432).

---

## Each test command shortcut's test command keeps its module folders under the shortcut's own folder in Mill's output folder.

**Alternatives**

- One fixed location for every test command's module folders makes each test command clear the module folders that another test command left for the same module, and needs code to set the location.

**Reasoning** The test command already places its module folders beside its own task folder, so each test command shortcut gets its own module folders with no change to the test command.

**Costs** A user looks for a module's files in more than one place. A test command shortcut's child module named `modules` would use the same path in Mill's output folder as the shortcut's module folders, so a test command shortcut must not have a child module named `modules`.

**Settled by** [Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432).

---
