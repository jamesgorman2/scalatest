# A module that sets the arguments of `scalatest/test`: technical design

## Summary

A `mill` command that names only a module runs that module's default task. `scalatest/test` takes its arguments as strings in its own syntax, but a `ConsolidatedTest` module sets them as one typed value. This design makes a `ConsolidatedTest` module's default task an exclusive command that converts the module's typed value to the arguments of `scalatest/test` and runs `scalatest/test`.

## Components

### `ConsolidatedTest` trait (new)

`org.scalatest.mill.ConsolidatedTest` is the public trait in the Mill plugin that a build's module extends to set the arguments of `scalatest/test` (`SPECIFICATION.md` § Scope; `../ARCHITECTURE-MODULES.md` § Mill plugin, `ConsolidatedTest` module). The requirements below that the run command be exclusive and public, and that the trait be a `DefaultTaskModule`, rest on `../research/mill-module-default-command.md` § 2.2 and § 3.2.

- **Responsibility.** When a `mill` command names only a module that mixes in the trait, the trait makes the command run `scalatest/test` with the arguments the module sets (`SPECIFICATION.md` § Acceptance criteria, Rule **A mill command naming only a `ConsolidatedTest` module runs `scalatest/test`**).
- **Public API.** The trait's abstract member `arguments` (`SPECIFICATION.md` § Scope) returns a `Scalatest.Consolidation.Arguments` (§ Argument value). `arguments` is a plain method, not a task.
- **Run command.** The trait declares one command, the *run command*: a `Task.Command(exclusive = true)` whose only parameter is the `Evaluator`. Without `exclusive = true`, `TestCommand.run` fails at its first use of the `Evaluator`.
  - The run command is public, because the build root's `Discover` leaves out a private or qualified-private command, and Mill then cannot resolve the module's default task.
  - `mill __.<name>` runs every task called `<name>` in the build, a `ConsolidatedTest` module's run command included. The run command's name is therefore not the name of any task of Mill's own modules, so that `mill __.testForked` does not run `scalatest/test` (`SPECIFICATION.md` AC-005).
  - The run command is not named `consolidated`. Mill writes a command's result to `<name>.json` in its module's folder, the folder where an `-f` for `J` without a path writes `consolidated.json`.
  - The run command takes no parameter that reads a token from the command line: the reader that `millEvaluatorTokenReader` gives for the `Evaluator` is a `mainargs.TokensReader.Constant`. Mill therefore refuses any argument given after the module's name while it resolves the command line, before any task runs (`SPECIFICATION.md` AC-006).
    - At Mill `1.3.1`, `Resolve.invokeCommand0` (`core/resolve/src/mill/resolve/Resolve.scala`) groups a command's arguments with mainargs `0.7.8`'s `TokenGrouping.groupArgs`, which allows leftover tokens only where a parameter's reader is a `TokensReader.Leftover`.
    - Where no parameter's reader is a `TokensReader.Leftover`, `groupArgs` fails with `MismatchedArguments` naming every token that no parameter reads, and `invokeCommand0` returns that failure as the resolution's `Result.Failure`.
  - The run command's body hands `TestCommand.run` the `Evaluator`, the run command's own task context from `Task.ctx`, and the argument value's conversion (§ Argument value). The run command's body holds no other logic.
- **Default task.** The trait extends `mill.api.DefaultTaskModule`, and its `defaultTask()` returns the run command's name. Without `DefaultTaskModule`, `mill <module>` finds no task to run.
  - A test module is itself a `DefaultTaskModule`, whose `defaultTask()` returns `testForked`. Scala's types cannot exclude a test module from the modules that mix in the trait.
  - The trait's `defaultTask()` is therefore final and declared without `override`, so that a module mixing in both the trait and a test module trait, such as `ScalaTests`, fails to compile in either order (`SPECIFICATION.md` § Acceptance criteria, Rule **A `ConsolidatedTest` module that the plugin does not take is refused**, AC-008). A test module trait mixed in after the trait overrides a final member. A test module trait mixed in before the trait leaves the trait's `defaultTask()` overriding a concrete member without `override`.
- **Reserved names.** The trait declares public final members named `modules` and `consolidated`, each of a type that Mill treats as neither a task nor a module, such as `Unit`. In a module that mixes in the trait, a child module, a task that is not a command, or a command without parameters overrides the trait's final member of the same name. A build in which any of these is named `modules` or `consolidated` therefore fails to compile (`SPECIFICATION.md` § Scope and § Acceptance criteria, Rule **A `ConsolidatedTest` module that the plugin does not take is refused**, AC-008). A private member would not clash, so each member is public.
  - A command named `modules` or `consolidated` that takes parameters overloads the trait's final member of the same name rather than overriding it, so the build compiles (`SPECIFICATION.md` § Scope).
- **No parameter.** A cross module can be a `ConsolidatedTest` module, through its cross trait (`SPECIFICATION.md` § Scope).
  - Mill `1.3.1`'s `Cross` macro builds each cross module's class with Scala 3's macro reflection API. The class's only parents are `mill.api.Module.BaseClass` and the *cross trait*, the trait that the build passes to `Cross`. The macro passes no argument to any parameter of a trait that the cross trait extends, a context parameter included (`com.lihaoyi:mill-core-api_3`, `mill/api/internal/CrossMacros.scala`).
  - A cross module whose cross trait extends a trait with a parameter therefore fails to compile.
  - So that a cross trait can extend `ConsolidatedTest`, `ConsolidatedTest` takes no parameter, context parameters included.
- **Boundaries.** The trait's one seam is the `mill` command line resolving a selector to the run command. A selector resolves to the run command in two ways: through the module's default task, as in `mill integrationTests`, and through a `__` selector, as in `mill __.<name>`. The seam's wiring is:
  - Mill's resolution of a module to its default task, and of a `__` selector to the tasks with that name;
  - the build root's `Discover` entry for the run command, which Mill derives in the build code it generates. That generated code imports the reader `millEvaluatorTokenReader` for the `Evaluator` parameter (Mill `1.3.1`, `runner/meta/src/mill/meta/CodeGen.scala`);
  - the `Evaluator` that Mill gives the exclusive command.

### `TestCommand.run` (changed)

`TestCommand.run` carries out an evaluation of `scalatest/test`. `TestCommandModule.test` and a `ConsolidatedTest` module's run command each call it. The *calling module's folder* is the folder that `../ARCHITECTURE-MODULES.md` § Mill plugin, `ConsolidatedTest` module gives for the module folders of `scalatest/test`. This feature changes `TestCommand.run` as follows:

- `TestCommand.run` works out the calling module's folder once.
- `TestCommand.run` takes a conversion, a function that takes the calling module's folder and returns the arguments of `scalatest/test`. `TestCommandModule.test`'s conversion ignores the folder it is given and returns the arguments given to `TestCommandModule.test`.
- `TestCommand.run` puts the module folders in the folder `modules` in the calling module's folder (`SPECIFICATION.md` § Acceptance criteria, Rule **`scalatest/test` run by a `ConsolidatedTest` module keeps its module folders in that module's own folder**, AC-012).

### Argument value (new)

- **Responsibility.** The argument value holds a `ConsolidatedTest` module's arguments as typed values (`SPECIFICATION.md` § Scope), and converts them to the arguments of `scalatest/test` (`SPECIFICATION.md` § Acceptance criteria, Rules **A `ConsolidatedTest` module's class globs and framework arguments select the tests that run** and **A `ConsolidatedTest` module's output arguments choose the outputs of `scalatest/test`**).
- **Key classes and functions.**
  - `org.scalatest.mill.Scalatest` is a public object, and `Scalatest.Consolidation` is a public object inside it. `Scalatest.Consolidation` holds the `select` that starts a chain (`SPECIFICATION.md` § Scope) and the output values `H`, `P` and `J`.
  - `Scalatest.Consolidation.Arguments` is the argument value, a public final class. `Arguments` has every method that `SPECIFICATION.md` § Scope lists, including `select`.
  - Each set of output letters that an output argument takes has its own public final class: one each for `H`, `P`, `J`, and `H` with `P`. Each class of output letters holds the formatting and filtering characters given to it. Each class of output letters has one member for each character that `SPECIFICATION.md` § Scope lets follow its letters, and each member named for a character returns the same class with that character added. The member `P` of the class for `H` and the member `H` of the class for `P` each return the class for `H` with `P`, keeping the characters already given.
  - Each output method's parameter type is a sealed public trait that only the classes the method takes extend:
    - for `.o`, the classes for `H`, `P`, and `H` with `P`;
    - for `.f` with a path, all four classes;
    - for `.f` without a path, the classes for `J`, `H`, and `H` with `P`.

    An output method given a wrong set of letters is therefore given a type that the method's parameter does not take, and a character that may not follow a set of letters is a member that the letters' class lacks (`SPECIFICATION.md` § Acceptance criteria, Rule **A `ConsolidatedTest` module that the plugin does not take is refused**, AC-008).
- **Module selectors.** `select`, on `Scalatest.Consolidation` and on `Arguments`, has two forms (`TECHNICAL-DESIGN-DECISIONS.md` "`select` takes each module as an inline parameter, and expands it to the module's `moduleSegments.render` in the build's own code."):
  - a form that takes a first `String` and any number more, and holds each as a module selector;
  - an inline form that takes a first `mill.javalib.TestModule` and any number more. The parameter's type is `TestModule`, so that a chain giving a module that is not a test module does not compile (`SPECIFICATION.md` § Acceptance criteria, Rule **A `ConsolidatedTest` module that the plugin does not take is refused**, AC-008). The inline form's body passes each module's `moduleSegments.render` to the `String` form. The body is inlined into the build's own code, so the build asks Mill for each module's name when it builds the `ConsolidatedTest` module's argument value.

  `render` writes a cross module's name with dots, such as `foo.3_3_8.test`, which is how `scalatest/test` names a module. `mill resolve` resolves a cross module's name written with dots (`../research/mill-module-selector-from-type.md` § 2). `scalatest/test` resolves each module selector with `Evaluator.resolveModulesOrTasks` (`MillModuleSelection.modulesResolvedBy` in `mill-plugin/plugin/src/org/scalatest/mill/MillModuleSelection.scala`). At Mill `1.3.1`, `Evaluator.resolveModulesOrTasks` parses and resolves a selector through the same `Resolve.resolve` as `mill resolve`'s `Evaluator.resolveSegments`, so `scalatest/test` also resolves a cross module's name written with dots.
- **Paths.** `.f` and `.fileReporter` each take a path in three forms:
  - a `String`, which the argument value holds as given;
  - an inline form for `os.Path`, whose body passes the path's `toString` to the `String` form;
  - an inline form for `os.SubPath`, whose body passes the path's `toString` to the `String` form.

  An `os.SubPath`'s `toString` is relative, so `TestCommandArguments.parse` resolves it against the workspace root, as it resolves a relative `String`.
- **Inline expansions.** The bodies of the inline forms call only public members of `Scalatest.Consolidation` and `Arguments`, because where an inline method's body reaches a private member, the build's code links to a generated public accessor of that member. The signature of such a generated accessor cannot change without breaking every build compiled against it.
- **Boundaries.** The argument value's seams are its inline forms: the module form of `select` meets Mill's module naming, and the path forms of `.f` and `.fileReporter` meet os-lib. Each seam passes values only to its `String` form (**Module selectors**, **Paths**).
- **Fields.** No call changes the argument value that the call is made on (`SPECIFICATION.md` § Acceptance criteria, Rule **A `ConsolidatedTest` module can override an argument of the argument value it starts from**, AC-010 and AC-011). The argument value holds:
  - the module selectors, as the `ModuleSelectorArgument`s that the `String` form of `select` builds, in call order, with at least one;
  - the `-o`: none, or the `-o` of the latest call that sets one, with its output letters and characters, or with no output letters;
  - the `-f`, in call order, each with its output letters and characters, and either its path as a `String` or no path;
  - the class globs, as the `ClassGlob`s that `classes` builds, in call order;
  - the `-D` entries, one for each key, holding the value of the latest entry for that key, in the order each key was first given;
  - the `-n`, `-l`, `-m`, `-w`, `-t` and `-z` arguments, each a flag and its `String`, in call order;
  - the thread count, span scale factor, sorting timeout, seed, and slowpoke delay and period, each either none or the value of its latest call.

  `classes`, and the methods that take a tag, a package name or a test name, take `String`s, because the build's classpath holds neither the test modules' classes nor their tag annotations.
- **Conversion.** A method of the argument value takes the `ConsolidatedTest` module's own folder as a `java.nio.file.Path`. The method returns the arguments of `scalatest/test` as the strings `TestCommandArguments.parse` reads (`mill-plugin/README.md` § Running `scalatest/test`), in this order (`TECHNICAL-DESIGN-DECISIONS.md` "A `ConsolidatedTest` module's argument value converts to strings that `TestCommandArguments.parse` reads…"):
  1. each module selector;
  2. the `-o`, where one is set: `-o` joined to its output letters and characters, or `-o` alone for `.o()`;
  3. each `-f`: `-f` joined to its output letters and characters, then its path. For an `-f` without a path, the path is the absolute path, in the `ConsolidatedTest` module's own folder, of the file that `SPECIFICATION.md` § Scope names;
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

  The plugin's internal argument types, such as `ModuleSelectorArgument`, `ClassGlob` and `OutputCharacters`, stay `private[mill]`. The argument value holds `ModuleSelectorArgument`s and `ClassGlob`s only in private fields, and no public member of the argument value's types takes or returns an internal argument type.
- **Free of Mill types.** The run-time classpath of the plugin's unit tests, `plugin.test`, has no Mill or os-lib class beyond `mill-core-api-daemon` and its dependencies (`.docs/learnings/mill-build-tooling.md`, the learning of 2026-11-27 on `compileMvnDeps`).
  - Only the inline forms of `select`, `.f` and `.fileReporter` name a Mill or os-lib type. The compiler does not emit an inline method, so the plugin's bytecode names no such type (`../research/mill-module-selector-from-type.md` § 5.1).
  - `Scalatest`, `Scalatest.Consolidation`, `Arguments`, the classes of the output letters and their companions declare no non-inline member that names a Mill or os-lib type. Under `plugin.test`'s run-time classpath, a non-inline member that names a Mill or os-lib type makes `getDeclaredMethods` on its class throw `NoClassDefFoundError` (`../research/mill-module-selector-from-type.md` § 5.2).
  - Scala's overload resolution needs the parameter types of every method of the called name, so a call to the `String` form of `select`, `.f` or `.fileReporter` compiles only where `TestModule`, `os.Path` and `os.SubPath` are on the compile classpath. `plugin.test` therefore compiles against Mill's `mill-libs`, which brings `mill.javalib` and os-lib, as a compile-only dependency in its `compileMvnDeps`. `plugin.test`'s run-time classpath is unchanged (`TECHNICAL-DESIGN-DECISIONS.md` "`plugin.test` compiles against `mill-libs`, so the argument value's methods keep one name for their `String` and inline forms.").
  - A test in `plugin.test` therefore reaches the `String` forms, the classes of the output letters and the conversion. A call to a `String` form loads no Mill or os-lib class when it runs, because the inline forms leave nothing in the bytecode. The inline forms need a `TestModule`, an `os.Path` or an `os.SubPath` at run time. Only a test in `plugin.millTest` or a testkit test reaches them, because each runs with `mill-libs` on its classpath.
  - This feature updates `mill-plugin/CONTRIBUTING.md` § Testing the plugin to state what `plugin.test` compiles against and what it runs with.
