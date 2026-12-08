# A module that sets a test command's arguments: technical design

## Summary

A `mill` command that names only a module runs that module's default task. The test command takes its arguments as strings in its own syntax, but a test command shortcut sets them as one typed value (`SPECIFICATION-DECISIONS.md` "A build gives a test command shortcut its arguments as one value whose kinds of argument hold typed values…"). This design makes a test command shortcut's default task an exclusive command that converts the shortcut's typed value to the test command's arguments and runs the test command.

## Components

### Test command shortcut trait (new)

`org.scalatest.mill.TestCommandShortcut` is the public trait in the Mill plugin that makes a module a test command shortcut (`SPECIFICATION.md` § Scope). The requirements below that the run command be exclusive and public, and that the trait be a `DefaultTaskModule`, rest on `../research/mill-module-default-command.md` § 2.2 and § 3.2.

- **Responsibility.** When a `mill` command names only a module that mixes in the trait, the trait makes the command run the test command with the arguments the module sets (`SPECIFICATION.md` § Acceptance criteria, Rule **A mill command naming only a test command shortcut runs the test command**).
- **Public API.** The trait's abstract member `arguments` (`SPECIFICATION.md` § Scope) returns a `Scalatest.Consolidation.Arguments` (§ Argument value). `arguments` is a plain method, not a task.
- **Run command.** The trait declares one command, the *run command*: a `Task.Command(exclusive = true)` whose only parameter is the `Evaluator`. Without `exclusive = true`, the test command fails at its first use of the `Evaluator`.
  - The trait's file does not import `mill.util.TokenReaders.millEvaluatorTokenReader`. A `Discover` needs the reader for the `Evaluator` parameter in scope where the `Discover` is derived, not where the command is declared (`.docs/learnings/mill-build-tooling.md`, the learning of 2026-11-14 on `mainargs.TokensReader[mill.api.Evaluator]`). The build root's `Discover` is derived in Mill's generated build code, which imports `mill.util.TokenReaders.given` (Mill `1.3.1`, `runner/meta/src/mill/meta/CodeGen.scala`). An import in the trait's file would be unused, and `plugin.compile` fails on an unused import under `-Werror`.
  - The run command is public, because the build root's `Discover` leaves out a private or qualified-private command, and Mill then cannot resolve the module's default task.
  - `mill __.<name>` runs every task called `<name>` in the build, a test command shortcut's run command included. The run command's name is therefore not the name of any task of Mill's own modules, so that `mill __.testForked` does not run the test command (`SPECIFICATION.md` AC-005).
  - The run command is not named `consolidated`. Mill writes a command's metadata to `<name>.json` in its module's folder, the folder where an `-f` for `J` without a path writes `consolidated.json`.
  - The run command takes no parameter that reads a token from the command line: the reader that `millEvaluatorTokenReader` gives for the `Evaluator` is a `mainargs.TokensReader.Constant`. Mill therefore refuses any argument given after the module's name while it resolves the command line, before any task runs (`SPECIFICATION.md` AC-006).
    - At Mill `1.3.1`, `Resolve.invokeCommand0` (`core/resolve/src/mill/resolve/Resolve.scala`) groups a command's arguments with mainargs `0.7.8`'s `TokenGrouping.groupArgs`, which allows leftover tokens only where a parameter's reader is a `TokensReader.Leftover`.
    - Without such a parameter, `groupArgs` fails with `MismatchedArguments` naming every token that no parameter reads, and `invokeCommand0` returns that failure as the resolution's `Result.Failure`.
  - The run command's body converts the shortcut's argument value to the test command's arguments, giving the conversion the shortcut's own folder, which is the parent of the `dest` folder of the run command's task context (§ Argument value). The body then hands the `Evaluator`, the run command's own task context from `Task.ctx` and those arguments to `TestCommand.run`, as `TestCommandModule.test` does. The body holds no other logic.
  - `TestCommand.run` puts the module folders in the folder `modules` beside the `dest` folder of the task context it is given. Because the run command passes its own task context, the module folders land under the shortcut's own folder in Mill's output folder, as `SPECIFICATION.md` § Scope requires.
- **Default task.** The trait extends `mill.api.DefaultTaskModule`, and its `defaultTask()` returns the run command's name. Without `DefaultTaskModule`, `mill <module>` finds no task to run.
  - A test module is itself a `DefaultTaskModule`, whose `defaultTask()` returns `testForked`. Scala's types cannot exclude a test module from the modules that mix in the trait.
  - The trait's `defaultTask()` is therefore final and declared without `override`, so that a module mixing in both the trait and a test module trait, such as `ScalaTests`, fails to compile in either order, as `SPECIFICATION.md` § Scope requires. A test module trait mixed in after the trait overrides a final member. A test module trait mixed in before the trait leaves the trait's `defaultTask()` overriding a concrete member without `override`.
- **Reserved names.** The trait declares public final members named `modules` and `consolidated`, each of a type that Mill treats as neither a task nor a module, such as `Unit`. A child module or task of either name in a module that mixes in the trait then overrides a final member, so the build fails to compile (`SPECIFICATION.md` § Scope). A private member would not clash, so each member is public.
- **Mill API.** The trait uses `DefaultTaskModule`, `Task.Command`, `Task.ctx` and `Evaluator`, which are public in `mill.api`. The build root's `Discover` gives the run command's `Evaluator` parameter the reader `mill.util.TokenReaders.millEvaluatorTokenReader`, which is public in `mill.util`. Mill's binary-compatibility policy covers both packages (`../research/mill-command-lifetime.md` § 7). Mill loads the trait whenever it loads the build, not only when the test command runs. The trait itself must therefore follow `../ARCHITECTURE-MODULES.md` § Mill plugin's rule on `@experimental`, `@internal` and `private[mill]` Mill API.
  - The run command is an evaluator command. Mill documents evaluator commands as experimental, and `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` § Mill lists them among the internals that Mill's compatibility policy does not cover.
  - Because Mill loads the trait with the build, a Mill release that changes evaluator commands can make every `mill` command of a build that defines a test command shortcut fail, not only the test command.
- **Boundaries.** The trait's one seam is the `mill` command line resolving a selector to the run command. A selector resolves to the run command in two ways: through the module's default task, as in `mill integrationTests`, and through a `__` selector, as in `mill __.<name>`. The seam's wiring is:
  - Mill's resolution of a module to its default task, and of a `__` selector to the tasks with that name;
  - the build root's `Discover` entry for the run command, with the reader that `millEvaluatorTokenReader` gives for the `Evaluator` parameter;
  - the `Evaluator` that Mill gives the exclusive command.

### Argument value (new)

- **Responsibility.** The argument value holds a test command shortcut's arguments as typed values (`SPECIFICATION.md` § Scope), and converts them to the test command's arguments (`SPECIFICATION.md` § Acceptance criteria, Rules **A test command shortcut's class globs and framework arguments select the tests that run** and **A test command shortcut's output arguments choose the test command's outputs**).
- **Key classes and functions.**
  - `org.scalatest.mill.Scalatest` is a public object, and `Scalatest.Consolidation` is a public object inside it. `Scalatest.Consolidation` holds the `select` that starts a chain (`SPECIFICATION.md` § Scope) and the output values `H`, `P` and `J`.
  - `Scalatest.Consolidation.Arguments` is the argument value, a public final class. `Arguments` has every method that `SPECIFICATION.md` § Scope lists, including `select`.
  - Each set of output letters that an output argument takes has its own public final class: one each for `H`, `P`, `J`, and `H` with `P`. Each such class holds the formatting and filtering characters given to it. Each such class has one member for each character that `SPECIFICATION.md` § Scope lets follow its letters. Each such member returns the same class with that character added. The class for `H` has a member `P`, and the class for `P` has a member `H`. Each of these two members returns the class for `H` with `P`, keeping the characters already given.
  - Each output method's parameter type is a sealed public trait that only the classes the method takes extend:
    - for `.o`, the classes for `H`, `P`, and `H` with `P`;
    - for `.f` with a path, all four classes;
    - for `.f` without a path, the classes for `J`, `H`, and `H` with `P`.

    A wrong set of letters is therefore a type the parameter does not take, and a wrong character is a missing member.
- **Module selectors.** `select`, on `Scalatest.Consolidation` and on `Arguments`, has two forms (`TECHNICAL-DESIGN-DECISIONS.md` "`select` takes each module as an inline parameter, and expands it to the module's `moduleSegments.render` in the build's own code."):
  - a form that takes a first `String` and any number more, and holds each as a module selector;
  - an inline form that takes a first `mill.javalib.TestModule` and any number more. The parameter's type is `TestModule` because `SPECIFICATION.md` § Scope requires that a chain giving a module that is not a test module does not compile. The inline form's body passes each module's `moduleSegments.render` to the `String` form. The body is inlined into the build's own code, so the build asks Mill for each module's name when it builds the shortcut's value.

  `render` writes a cross module's name with dots, such as `foo.2_13.test`, which is how the test command names a module. `mill resolve` resolves a cross module's name in that form (`../research/mill-module-selector-from-type.md` § 2). The test command resolves each module selector with `Evaluator.resolveModulesOrTasks` (`MillModuleSelection.modulesResolvedBy` in `mill-plugin/plugin/src/org/scalatest/mill/MillModuleSelection.scala`). At Mill `1.3.1`, `Evaluator.resolveModulesOrTasks` parses and resolves a selector through the same `Resolve.resolve` as `mill resolve`'s `Evaluator.resolveSegments`, so the test command resolves a cross module's name in that form too.
- **Paths.** `.f` and `.fileReporter` each take a path in three forms:
  - a `String`, which the argument value holds as given;
  - an inline form for `os.Path`, whose body passes the path's `toString` to the `String` form;
  - an inline form for `os.SubPath`, whose body passes the path's `toString` to the `String` form.

  An `os.SubPath`'s `toString` is relative, so `TestCommandArguments.parse` resolves it against the workspace root, as it resolves a relative `String`.
- **Inline expansions.** The bodies of the inline forms call only public members of `Scalatest.Consolidation` and `Arguments`. Where an inline method's body reaches a private member, the build links to a generated public accessor of that member, whose signature then cannot change without breaking builds compiled against it (`.docs/learnings/scalatest-internals.md`, the learning of 2026-11-14).
- **Boundaries.** The argument value's seams are its inline forms: the module form of `select` meets Mill's module naming, and the path forms of `.f` and `.fileReporter` meet os-lib. Each seam passes values only to its `String` form (**Module selectors**, **Paths**).
- **Fields.** The argument value holds:
  - the module selectors, as `String`s, in call order, with at least one;
  - the `-o`: none, or its output letters and characters;
  - the `-f`, in call order, each with its output letters and characters, and either its path as a `String` or no path;
  - the class globs, as `String`s, in call order;
  - the `-D` entries, one for each key, holding the value of the latest entry for that key, in the order each key was first given;
  - the `-n`, `-l`, `-m`, `-w`, `-t` and `-z` arguments, each a flag and its `String`, in call order;
  - the thread count, span scale factor, sorting timeout, seed, and slowpoke delay and period, each either none or the value of its latest call.

  Class globs, tags, package names and test names are `String`s, because the build's classpath holds neither the test modules' classes nor their tag annotations.
- **Conversion.** A method of the argument value takes the shortcut's own folder as a `java.nio.file.Path`. The method returns the test command's arguments as the strings `TestCommandArguments.parse` reads (`mill-plugin/README.md` § Running the test command), in this order (`TECHNICAL-DESIGN-DECISIONS.md` "A test command shortcut's argument value converts to strings that `TestCommandArguments.parse` reads…"):
  1. each module selector;
  2. the `-o`, where one is set: `-o` joined to its output letters and characters, or `-o` alone for `.o()`;
  3. each `-f`: `-f` joined to its output letters and characters, then its path. For an `-f` without a path, the path is the absolute path, in the shortcut's folder, of the file that `SPECIFICATION.md` § Scope names;
  4. a `--`, then the class globs;
  5. a second `--`, then the framework arguments:
     - each `-D` entry as `-D` joined to its key, `=` and its value;
     - `-P` joined to the thread count;
     - `-n`, `-l`, `-m`, `-w`, `-t` and `-z` each followed by its `String`;
     - `-F`, `-T` and `-S` each followed by its number;
     - `-W` followed by its two numbers.

     A number is written as Scala's `toString` writes it.

  The output letters are written `H`, `P` and `J`, the formatting characters `w` and `d`, and the filtering characters `c`, `x`, `e`, `o`, `m` and `r`. The conversion handles these cases of the `--`:
  - framework arguments without class globs, which give both `--` with nothing between them;
  - class globs without framework arguments, which give one `--`;
  - neither, which gives no `--`.

  The plugin's internal argument types, `ModuleSelectorArgument`, `OutputCharacters`, `OutputLetter`, `OutputFile` and `ClassGlob`, stay `private[mill]`. The public types neither expose nor reuse them.
- **Free of Mill types.** The run-time classpath of the plugin's unit tests, `plugin.test`, has no Mill or os-lib class beyond `mill-core-api-daemon` and its dependencies (`.docs/learnings/mill-build-tooling.md`, the learning of 2026-11-27 on `compileMvnDeps`).
  - Only the inline forms of `select`, `.f` and `.fileReporter` name a Mill or os-lib type. The compiler does not emit an inline method, so the plugin's bytecode names no such type (`../research/mill-module-selector-from-type.md` § 5.1).
  - `Scalatest`, `Scalatest.Consolidation`, `Arguments`, the classes of the output letters and their companions declare no non-inline member that names a Mill or os-lib type. Under `plugin.test`'s run-time classpath, one such member makes `getDeclaredMethods` on its class throw `NoClassDefFoundError` (`../research/mill-module-selector-from-type.md` § 5.2).
  - Scala's overload resolution needs the parameter types of every method of the called name, so a call to the `String` form of `select`, `.f` or `.fileReporter` compiles only where `TestModule`, `os.Path` and `os.SubPath` are on the compile classpath. `plugin.test` therefore compiles against Mill's `mill-libs`, which brings `mill.javalib` and os-lib, as a compile-only dependency in its `compileMvnDeps`. `plugin.test`'s run-time classpath is unchanged (`TECHNICAL-DESIGN-DECISIONS.md` "`plugin.test` compiles against `mill-libs`, so the builder's methods keep one name for their `String` and inline forms.").
  - An in-process test therefore reaches the `String` forms, the classes of the output letters and the conversion. A call to a `String` form loads no Mill or os-lib class when it runs, because the inline forms leave nothing in the bytecode. Only a testkit test reaches the inline forms, which need a `TestModule`, an `os.Path` or an `os.SubPath` at run time.
  - `mill-plugin/README.md` § Testing the plugin must state what `plugin.test` compiles against and what it runs with. That section's sentence "Its classpath has no os-lib classes." is then true only of the run-time classpath.
- **Mill API.** The expansions of the inline forms are part of the build's own classes, which Mill loads whenever it loads the build. `../ARCHITECTURE-MODULES.md` § Mill plugin's rule on `@experimental`, `@internal` and `private[mill]` Mill API therefore applies to what the expansions name, as it applies to the trait.
  - The expansions name `mill.javalib.TestModule`, `mill.api.Module.moduleSegments` and `mill.api.daemon.Segments.render`. At Mill `1.3.1`, `TestModule`, `moduleSegments` and `render` are each public, and none is marked `@experimental` or `@internal`, so the expansions meet the rule.
  - The build compiles the expansions against the Mill release that runs it. A Mill release that removes or moves `TestModule`, `moduleSegments` or `render` fails the build's compilation, not a run.
