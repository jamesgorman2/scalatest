# Decisions: a module that sets the arguments of `scalatest/test`

Decisions behind `SPECIFICATION.md`, oldest first.

## A build gives a `ConsolidatedTest` module its arguments as one value whose kinds of argument hold typed values, not strings in the syntax of `scalatest/test`.

**Alternatives**

- One `Seq[String]` in the syntax of `scalatest/test` leaves the build to place each `--` that separates class globs from framework arguments.
- A value whose kinds of argument hold strings in the syntax of `scalatest/test`, such as `-n samples.Slow`, shows a mistaken value only when the `ConsolidatedTest` module runs.

**Reasoning** A `ConsolidatedTest` module's arguments are the build author's API. Typed values name what each value is. Wherever a type can express the rule of `scalatest/test`, typed values also let the build's compilation reject a value that `scalatest/test` would refuse.

**Costs** Each flag, output letter, formatting or filtering character, or kind of argument that a later feature adds to `scalatest/test`, such as `--halt-on-failure`, needs a type before a `ConsolidatedTest` module can set it. The conversion from the typed value to the arguments of `scalatest/test` states the syntax of `scalatest/test` a second time, so it must change whenever that syntax changes.

**Settled by**

- [A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/431).
- [Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432).

---

## `scalatest/test` run by each `ConsolidatedTest` module keeps its module folders under that module's own folder in Mill's output folder.

**Alternatives**

- One fixed location for the module folders needs code to set the location, and lets `scalatest/test` run by one `ConsolidatedTest` module clear the module folder it kept for another `ConsolidatedTest` module that selects the same test module.

**Reasoning** `scalatest/test` already places its module folders beside the task folder of the command that runs it, which is a `ConsolidatedTest` module's default task or `scalatest/test` itself. Each `ConsolidatedTest` module therefore gets its own module folders with no change to `scalatest/test`.

**Costs** A user looks for a module's files in more than one place. A `ConsolidatedTest` module's child module named `modules` would have the same folder in Mill's output folder as the folder `modules` in which `scalatest/test` keeps that `ConsolidatedTest` module's module folders, so `ConsolidatedTest` reserves the name `modules`.

**Settled by** [Plan: A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/432).

---

## A later call to `.o`, `.P`, `.W`, `.F`, `.T` or `.S` replaces the earlier call of the same method, rather than adding to the arguments.

**Alternatives**

- Adding every call, and leaving `scalatest/test` or ScalaTest to refuse or ignore the extra argument, stops a build from overriding one of these arguments of a shared value.
- Tracking the calls in the value's type, so that a second call does not compile, also stops a build from overriding one of these arguments of a shared value.

**Reasoning** A build can define one value that several `ConsolidatedTest` modules start from, and have each `ConsolidatedTest` module override one of these arguments, such as its thread count. `scalatest/test` takes at most one `-o`. ScalaTest's runner takes the setting of each of `-P`, `-W`, `-F`, `-T` and `-S` from one argument only. A second call of `.o`, `.P`, `.W`, `.F`, `.T` or `.S` must therefore replace the earlier call.

**Costs** An accidental second `.o` silently replaces the first, where `mill scalatest/test` refuses a second `-o`.

**Settled by** [What is the typed model of a test command shortcut's arguments?](https://github.com/jamesgorman2/scalatest/issues/434)

---

## A build compiles where a `ConsolidatedTest` module has a command named `modules` or `consolidated` that takes parameters.

**Alternatives**

- A context parameter on `ConsolidatedTest` that refuses every member named `modules` or `consolidated` stops any cross module from being a `ConsolidatedTest` module.
- A refusal when the `ConsolidatedTest` module runs accepts the build and then fails it at run time, which the plugin must not do.

**Reasoning** No way was found to refuse a command that takes parameters and is named `modules` or `consolidated` while letting a cross module be a `ConsolidatedTest` module. A build that cannot make a cross module a `ConsolidatedTest` module must define one `ConsolidatedTest` module for each cross value by hand. By contrast, a build author can give a command that takes parameters another name.

**Costs** Mill writes the result of a command named `consolidated` that takes parameters to `consolidated.json` in the `ConsolidatedTest` module's own folder, the file that an `-f` for `J` without a path writes.

**Settled by** [A module that sets a test command's arguments - Respond to the review: refuse every member with a reserved name](https://github.com/jamesgorman2/scalatest/issues/446).

**See** `TECHNICAL-DESIGN.md` § Components, `ConsolidatedTest` trait, **No parameter.**

---
