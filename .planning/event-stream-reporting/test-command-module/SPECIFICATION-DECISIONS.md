# Decisions: a module that sets a test command's arguments

Decisions behind `SPECIFICATION.md`, oldest first.

## A build gives a test command shortcut its arguments as one value whose kinds of argument hold typed values, not strings in the test command's syntax.

**Alternatives**

- One `Seq[String]` in the test command's syntax leaves the build to place each `--` that separates class globs from framework arguments.
- A value whose kinds of argument hold strings in the test command's syntax, such as `-n samples.Slow`, shows a mistaken value only when the shortcut runs.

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

**Costs** A user looks for a module's files in more than one place. A test command shortcut's child module named `modules` would use the same path in Mill's output folder as the shortcut's module folders, so the name `modules` is reserved in every test command shortcut.

**Settled by** [Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432).

---

## A later call to `.o`, `.P`, `.W`, `.F`, `.T` or `.S` replaces the earlier call of the same method, rather than adding to the arguments.

**Alternatives**

- Adding every call, and leaving the test command or ScalaTest to refuse or ignore the extra argument, stops a build from overriding one of these arguments of a shared value.
- Tracking the calls in the value's type, so that a second call does not compile, also stops a build from overriding one of these arguments of a shared value.

**Reasoning** A build can define one value that several test command shortcuts start from, and have each shortcut override one of these arguments, such as its thread count. The test command takes at most one `-o`. ScalaTest's runner takes the setting of each of `-P`, `-W`, `-F`, `-T` and `-S` from one argument only. A second call of `.o`, `.P`, `.W`, `.F`, `.T` or `.S` must therefore replace the earlier call.

**Costs** An accidental second `.o` silently replaces the first, where `mill scalatest/test` refuses a second `-o`.

**Settled by** [What is the typed model of a test command shortcut's arguments?](https://github.com/jamesgorman2/scalatest/issues/434)

---

## A build compiles where a test command shortcut has a command named `modules` or `consolidated` that takes parameters.

**Alternatives**

- A context parameter on `TestCommandShortcut` that refuses every member named `modules` or `consolidated` stops any cross module from being a test command shortcut.
- A refusal when the test command shortcut runs accepts the build and then fails it, where the plugin must not accept a build that it then rejects at run time.

**Reasoning** No way was found to refuse a command that takes parameters and is named `modules` or `consolidated` while letting a cross module be a test command shortcut. A build that cannot make a cross module a test command shortcut must define one test command shortcut for each cross value by hand, whereas a build author can give a command that takes parameters another name.

**Costs** Mill writes the result of a command named `consolidated` that takes parameters to `consolidated.json` in the shortcut's own folder, the file that an `-f` for `J` without a path writes.

**Settled by** [A module that sets a test command's arguments - Respond to the review: refuse every member with a reserved name](https://github.com/jamesgorman2/scalatest/issues/446).

**See** `TECHNICAL-DESIGN.md` § Components, Test command shortcut trait, **No parameter.**

---
