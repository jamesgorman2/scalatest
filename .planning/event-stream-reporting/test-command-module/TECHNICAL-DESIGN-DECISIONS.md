# Decisions: a module that sets a test command's arguments: technical design

Decisions behind `TECHNICAL-DESIGN.md`, oldest first.

## `select` takes each module as an inline parameter, and expands it to the module's `moduleSegments.render` in the build's own code.

**Alternatives**

- A tuple of module types, as in `select[(core.it.type, build.util.it.type)]`, cannot name a cross module, and `Type.show` gives a module in a sub-folder the same text as a root module of the same name.
- A module's `ClassTag` name is the declaring trait's for a module declared in a trait, is one class for every value of a cross module, and is name-encoded.
- A parameter of a Mill type on a method that is not inline puts the type in the plugin's bytecode, which breaks the plugin's unit tests, whose classpath holds no Mill class beyond `mill-core-api-daemon`.

**Reasoning** The expansion asks Mill for the module's name when the build runs, so it gives Mill's own name for every module the build can reference, including a cross module whose cross value is not a literal. The compiler does not emit an inline method, so neither the parameter's type nor the expansion puts a Mill type in the plugin's bytecode. `render` is the form in which the test command names a module.

**Costs** Only a testkit test reaches the module form of `select`. Every object and class that holds an inline form is bound by **Free of Mill types** in `TECHNICAL-DESIGN.md` § Argument value.

**Settled by** [What is the typed model of a test command shortcut's arguments?](https://github.com/jamesgorman2/scalatest/issues/434)

**See** `../research/mill-module-selector-from-type.md` § 3, § 4 and § 5.

---

## A test command shortcut's argument value converts to strings that `TestCommandArguments.parse` reads, not to the plugin's parsed arguments.

**Alternatives** Building `TestCommandArguments` directly, through a new entry point that skips parsing, needs a second path for the refusals that only a run can make, such as of a thread count below 1, with messages that can drift from those of `mill scalatest/test`.

**Reasoning** With one parser, every refusal of a test command shortcut's arguments is the refusal that `mill scalatest/test` makes, with the same message. The plugin's internal argument types stay `private[mill]`, so the public API does not fix their shape.

**Costs** Each argument makes a round trip through a string, so a `String` value that the test command's syntax reads as something else, such as a module selector that starts with `-` or a class glob that is `--`, is read as `mill scalatest/test` would read it.

**Settled by** [What is the typed model of a test command shortcut's arguments?](https://github.com/jamesgorman2/scalatest/issues/434)

---
