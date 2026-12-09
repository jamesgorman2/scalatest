# Decisions: a module that sets the arguments of `scalatest/test`: technical design

Decisions behind `TECHNICAL-DESIGN.md`, oldest first.

## `select` takes each module as an inline parameter, and expands it to the module's `moduleSegments.render` in the build's own code.

**Alternatives**

- A tuple of module types, as in `select[(core.it.type, build.util.it.type)]`, cannot name a cross module, and `Type.show` gives a module in a sub-folder the same text as a root module of the same name.
- A module's `ClassTag` name is the declaring trait's name for a module declared in a trait, is the same for every value of a cross module, and is name-encoded.
- A parameter of a Mill type on a method that is not inline puts the type in the plugin's bytecode, which breaks the plugin's unit tests, whose run-time classpath holds no Mill class beyond `mill-core-api-daemon`.

**Reasoning** The expansion asks Mill for the module's name when the build runs, so it gives Mill's own name for every module the build can reference, including a cross module whose cross value is not a literal. The compiler does not emit an inline method, so neither the parameter's type nor the expansion puts a Mill type in the plugin's bytecode. `render` is the form in which `scalatest/test` names a module.

**Costs** A test of the module form of `select` runs in `plugin.millTest`, apart from the argument value's other tests, which run in `plugin.test`. Every object and class that holds an inline form is bound by **Free of Mill types** in `TECHNICAL-DESIGN.md` § Argument value.

**Settled by** [What is the typed model of a test command shortcut's arguments?](https://github.com/jamesgorman2/scalatest/issues/434)

**See** `../research/mill-module-selector-from-type.md` § 3, § 4 and § 5.

---

## A `ConsolidatedTest` module's argument value converts to strings that `TestCommandArguments.parse` reads, not to the plugin's parsed arguments.

**Alternatives** Building `TestCommandArguments` directly, through a new entry point that skips parsing, needs a second path for the refusals that only a run can make, such as of a thread count below 1, with messages that can drift from those of `mill scalatest/test`.

**Reasoning** With one parser, every refusal of a `ConsolidatedTest` module's arguments is the refusal that `mill scalatest/test` makes, with the same message. The plugin's internal argument types stay `private[mill]`, so the public API does not fix their shape.

**Costs** Each argument makes a round trip through a string, so a `String` value that the syntax of `scalatest/test` reads as something else, such as a module selector that starts with `-` or a class glob that is `--`, is read as `mill scalatest/test` would read it.

**Settled by** [What is the typed model of a test command shortcut's arguments?](https://github.com/jamesgorman2/scalatest/issues/434)

---

## `plugin.test` compiles against `mill-libs`, so the argument value's methods keep one name for their `String` and inline forms.

**Alternatives**

- Distinct names for the inline forms give each of `select`, `.f` and `.fileReporter` a second name.
- Same-name inline extension methods in a separate object need one import in each build file that uses them, and a missing import gives a bare type mismatch that does not mention the import.
- Same-name inline extension methods in the receiver's companion object rest on compiler behaviour that the Scala 3 reference does not state: that an extension method is tried when the same-named member does not apply.
- Testing the argument value only in `plugin.millTest` loses `plugin.test`'s test helpers, which the tests of AC-002 to AC-004 run through.

**Reasoning** Plain same-name overloads give the build author the one name per method that `SPECIFICATION.md` § Scope states, with no import, by rules the Scala 3 reference states. The inline forms leave nothing in the bytecode, so a call to a `String` form loads no Mill or os-lib class when the test runs.

**Costs** A unit test in `plugin.test` that wrongly uses a Mill or os-lib type now compiles and fails only when it runs, with `NoClassDefFoundError`, where before it failed to compile.

**Settled by** [What is the typed model of a test command shortcut's arguments?](https://github.com/jamesgorman2/scalatest/issues/434)

**See** `../research/mill-module-selector-from-type.md` § 7.

---
