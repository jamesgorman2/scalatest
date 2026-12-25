# Deriving a module selector from a module's type or reference, and overloading its inline forms, at Mill 1.3.1

This note covers, at Mill `1.3.1` and Scala `3.9.0`:

- what `Type.show`, `ClassTag.runtimeClass.getName` and a macro's owner chain give for a module object referenced from a build, and whether each maps to the module's selector;
- whether a macro taking module values as terms, as in `select(core.it, util.it)`, can derive each selector at compile time, and how that compares with the type-tuple form;
- whether a bound against `mill.api.Module` on an `inline` method or macro leaves a reference to Mill in the declaring class's bytecode, and what does reference Mill at run time;
- whether a test can call a plain `String` overload whose name also has `inline` overloads taking Mill or os-lib types, on a classpath without those types, and which arrangements let it.

Question: asked for the fluent builder of the test command shortcut (the feature [A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/431)), whose classes `plugin.test` must load at run time without Mill classes beyond `mill-core-api-daemon`, though it compiles against Mill and os-lib (`mill-plugin/build.mill`, `object test`; `.docs/learnings/mill-build-tooling.md`, the learning of 2026-11-27; `mill-plugin/CONTRIBUTING.md` § Testing the plugin). Facts only; no design is chosen.

Each answer is marked **Observed** (seen in a probe, § 1 and § 7.1), **Source** (read in a cited source) or *inferred* (follows from those, not run).

## Short answer

- **`Type.show` does not map reliably** (Observed, § 3.1). It gives `package_.this.core.it.type` for a root module and `build_.package_.util.it.type` for a sub-folder module referenced from the root. Inside `util/package.mill`, the same `util.it` shows as `package_.this.it.type`, which does not say which folder's `package_` it is. A cross module cannot be written as a singleton type at all: `foo("2.13").test.type` fails to parse.
- **`ClassTag.runtimeClass.getName` does not map reliably** (Observed, § 3.2). The package names the folder (`build_.util.package_$it$` is `util.it`), but:
  - a module declared in a trait gives the trait's name (`build_.package_$Shared$it$` for `shared.it`);
  - every cross value gives the same class (`build_.package_$FooModule$test$`);
  - names are encoded (`api-v2` becomes `api$minusv2`).
- **The owner chain fails for a module declared in a trait and for a cross module; the type's prefix chain fails only for the cross module** (Observed, § 3.3). The owner chain stops at the trait (`it < Shared`, `test < FooModule`). The singleton type's prefixes (`TermRef(TermRef(ThisType(package_), shared), it)`) give `shared.it`, and give `util.it` from inside `util/package.mill`. Neither carries a cross value.
- **A term macro derives every tested selector from the argument's tree, cross modules included, when each cross value is a literal** (Observed, § 4.1). `select(core.it, build.util.it, util.nested.it, shared.it, deep.inner.it, foo("2.13").test, foo("3").test)` gave `core.it`, `util.it`, `util.nested.it`, `shared.it`, `deep.inner.it`, `foo[2.13].test` and `foo[3].test`, matching Mill's own segments. It fails for a cross value held in a `val` and for a module reached through a `val`.
- **A term macro can instead expand each argument to `m.moduleSegments.renderBracketSyntax` in the build's own code** (Observed, § 4.2). That gave the right selector for every case, non-literal cross values included, at the build's run time. The Mill reference sits in the build's bytecode, not the plugin's.
- **The type-tuple form needs `.type` on each module and cannot name a cross module directly; the term form can** (Observed, § 4.3).
- **A bound on an `inline` method leaves no Mill reference in bytecode, because inline methods are not emitted** (Observed, § 5.1). `inline def selectBounded[T <: Tuple](using Tuple.Union[T] <:< mill.api.Module)` and `inline def singleBounded[T <: mill.api.Module]` had no method in the class files. A macro implementation that names `mill.api.Module` in a quote or `TypeRepr.of` holds it only as a pickled TASTy string.
- **A non-inline method whose signature names a Mill type breaks every macro of its object on a compile classpath without Mill** (Observed, § 5.2). With `def plainBounded[T <: mill.api.Module](t: T)` in the same object as the macro implementations, compiling a test that expands any of that object's macros crashed the compiler with `java.lang.NoClassDefFoundError: mill/api/Module`, from `Class.getMethod` in `dotty.tools.dotc.quoted.Interpreter.getMethod`. Moved to its own object, the tests compiled and passed. Loading that object worked, but `getDeclaredMethods` on it threw `NoClassDefFoundError` and aborted the suite. *Inferred:* `plugin.test` compiles against Mill, so the compile crash would not occur there; `getDeclaredMethods` at its run time would still throw.
- **A call to a name that has an `inline` overload taking a type absent from the compile classpath does not compile** (Observed, § 7). On the probes' test classpath, `scalatest` and `mill-core-api-daemon` only, `Entry.select("core.it")`, `Builder.f(J, "reports/x.json")`, `Builder.fileReporter("x.json", J)` and `Builder.f(J)` each failed with `Cannot resolve reference to type mill.javalib.type.TestModule.` or `Cannot resolve reference to type os.type.SubPath.`, then `The classfile defining the type might be missing from the classpath.` It is the same on an object and on a class, and for an alternative of another arity. Reading the TASTy is not the cause: calls to the other names of the same object and class compiled and ran.
- **`plugin.test` can call the `String` form of such a name** (Observed in the probe `aCompileMill`, § 7.3). It compiles against `plugin.compileMvnDeps`, `mill-libs`, which brings Mill and os-lib (`mill-plugin/build.mill`, `object test`). A test there that names a Mill type compiles and fails only at run time, which has os-lib and no Mill beyond `mill-core-api-daemon`.
- **Four arrangements made the `String` forms callable on a test classpath without Mill and os-lib; build authors called every form in a Mill `1.3.1` build** (Observed, § 7.2, § 7.3): distinct names for the inline forms; same-name `inline` extension methods in a separate object the build imports; same-name `inline` extension methods in the companion of the receiver's class, which needs no import; and the overloads unchanged, with `mill-libs` added to the test module's `compileMvnDeps`. `plugin.test` already uses the last, so the other three matter only to a test module that does not compile against Mill.

## Sources

| Tag | Source | Version |
|---|---|---|
| `[mill]` | <https://github.com/com-lihaoyi/mill> | tag `1.3.1` (`e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f`) |
| `[inline]` | <https://docs.scala-lang.org/scala3/reference/metaprogramming/inline.html> | read 2026-12-08 |
| `[macros]` | <https://docs.scala-lang.org/scala3/reference/metaprogramming/macros.html> | read 2026-12-08 |
| `[plugin]` | this repository, `mill-plugin/plugin/src/org/scalatest/mill/` | `d5cd9d988` |
| `[ext]` | <https://docs.scala-lang.org/scala3/reference/contextual/extension-methods.html> | read 2026-12-08 |

Permalink base: `https://github.com/com-lihaoyi/mill/blob/e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f/`. Paths are relative to the `[mill]` root. Abbreviations:

- `CG` is `runner/meta/src/mill/meta/CodeGen.scala`.
- `CGC` is `core/constants/src/mill/constants/CodeGenConstants.java`.
- `MC` is `core/api/src/mill/api/ModuleCtx.scala`.
- `SEG` is `core/api/daemon/src/mill/api/daemon/Segments.scala`.
- `CR` is `core/api/src/mill/api/Cross.scala`.

## 1. What was run

Two throwaway Mill `1.3.1` builds, outside the repository and not committed, run with `mill-plugin/mill.bat` and `.mill-version` `1.3.1`.

- **The macro build.** One module, `sel`, Scala `3.9.0`, compile-only on `com.lihaoyi::mill-libs:1.3.1`, published with `publishM2Local` to a scratch Maven repository as `probesel::probesel::0.1`. Its object `probesel.Sel` holds:
  - the sketch's `single`, `of` and `classNamesOf`, as given;
  - `describeType[T]`, a macro printing `Type.show`, the `TypeRepr` structure, the owner chain of the type's term symbol, and a selector derived from each of the owner chain and the prefix chain;
  - `describeTerm(inline x: Any)` and `select(inline xs: Any*)`, macros deriving a selector from each argument's tree (§ 4.1);
  - `segmentsOf(inline xs: Any*)`, a macro expanding each argument `m` to `'{ $m.moduleSegments.render + " / " + $m.moduleSegments.renderBracketSyntax }`;
  - `selectBounded[T <: Tuple](using Tuple.Union[T] <:< mill.api.Module)` and `singleBounded[T <: mill.api.Module]`, both `inline`;
  - `selectChecked[T <: Tuple]`, a macro reporting an error for each element type not `<:<` `TypeRepr.of[mill.api.Module]`;
  - `fromStrings(selectors: String*)`, a plain method naming no Mill type;
  - first in `Sel`, then in its own object `PlainBounded`: `def plainBounded[T <: mill.api.Module](t: T): String`.

  Beside it, `final class Builder(val selectors: List[String])`.
- **The macro build's tests.** `sel.test`: `ScalaTests` with `TestModule.ScalaTest`, depending only on `scalatest` and `mill-core-api-daemon:1.3.1`. That matches `plugin.test`'s run-time classpath, except that `plugin.test` also runs with os-lib. It does not match `plugin.test`'s compile classpath, which adds `mill-libs` (`mill-plugin/build.mill`, `object test`). One suite calls `fromStrings`, `of` and `classNamesOf` on `(String, Option[Int])`, `Builder`, `Sel.getClass.getDeclaredMethods`, and `Class.forName`, initialisation and `getDeclaredMethods` on `PlainBounded$`.
- **The consumer build.** Header `//| mvnDeps: - "probesel::probesel::0.1"`. Modules (none compiled; `ScalaModule`s with `ScalaTests`):

  | Selector | Where it is declared |
  |---|---|
  | `core`, `core.it` | `build.mill`, `object core { object it }` |
  | `shared.it` | `build.mill`, `trait Shared { object it }`, `object shared extends Shared` |
  | `foo[2.13].test`, `foo[3].test` | `build.mill`, `trait FooModule extends Cross.Module[String] { object test }`, `object foo extends Cross[FooModule]("2.13", "3")` |
  | `api-v2.it` | `build.mill`, ``object `api-v2` { object it }`` |
  | `util.it`, `util.nested.it` | `util/package.mill`, ``object `package` { object it; object nested { object it } }`` |
  | `deep.inner.it` | `deep/inner/package.mill`, under an empty `deep/package.mill` |

  `object probe` in `build.mill` has a command `show` that prints each module's `moduleSegments.render` and `getClass.getName` (the ground truth), then each macro's result. `util/package.mill` has a `def probeLines` that calls the macros from inside the sub-folder. A further object `negative`, added and removed, held calls that should not compile.
- **Runs.** `sel.compile`, `sel.test` (twice: with `plainBounded` in `Sel`, then in `PlainBounded`), `sel.publishM2Local`; in the consumer, `probe.show` from an empty `out/`, `resolve _` with each `negative` variant, `resolve foo.2_13.test` and `resolve 'foo[2.13].test'`. All with `--no-daemon --ticker false`. `javap -p` and `javap -v -p` on the macro build's classes and on the consumer's `build_/package_$probe$.class`.

Versions: Mill `1.3.1`, which compiles the build with Scala `3.9.0` (`out/mill-build/scalaVersion.json`); Java 21; Windows 11 (`10.0.22631`), x86-64.

## 2. What Mill generates from `build.mill` and `package.mill`

Source, confirmed by the generated files under `out/mill-build/generatedScriptSources.dest/wrapped/`.

- Every build file's code goes into package `build_` plus the file's folder segments: `build.mill` into `build_`, `util/package.mill` into `build_.util` (`CG` lines 151–156; `CGC` `globalPackagePrefix = "build_"`).
- The wrapper is named `package_` (`CGC` `wrapperObjectName`). Each build file yields an `object package_ extends package_` and a class `package_` that holds the user's code (`CG` lines 568–572, 579–643):
  - with ``object `package` extends …`` in the file, that object becomes `class package_`, extending a generated stub over the original parent (`CG` lines 579–634);
  - without it, as in a root `build.mill` of top-level objects, the code goes inside `abstract class package_ extends _root_.mill.util.MainRootModule { this: package_.type => … }` (`CG` lines 636–643).
- A file's sub-folders become members of its `package_`: an abstract `def util: _root_.build_.util.package_.type` in the class and a `final lazy val util` in the object (`CG` lines 203–213). Every user module object is therefore a member of some `package_` class, directly or nested in other objects.
- `build` in the user's code is an import alias, `import build_.{package_ => build}` (`CG` lines 175–178).
- At run time, Mill names a module from `sourcecode.Enclosing`'s last segment, appended to the enclosing module's segments, unless `OverrideMapping.computeSegments` gives others (`MC` lines 111–141). A cross module's segment is the cross values (`CR` line 279, `apply(arg0: Any, args: Any*)`).
- `Segments.render` writes a cross value with `.`, `/` and `:` replaced by `_`, joined by `.`: `foo.2_13.test` (`SEG` lines 33–58). `renderBracketSyntax` writes `foo[2.13].test` (`SEG` lines 64–67). `mill resolve foo.2_13.test` and `mill resolve 'foo[2.13].test'` both printed `foo.2_13.test` and exited 0 (Observed). The plugin names a module with `render` (`[plugin]` `MillModuleSelection.scala` line 35).

## 3. Question 1: a module's type

The ground truth, from `probe.show` (Observed):

| Selector (`render`) | `getClass.getName` |
|---|---|
| `core.it` | `build_.package_$core$it$` |
| `core` | `build_.package_$core$` |
| `util.it` | `build_.util.package_$it$` |
| `util.nested.it` | `build_.util.package_$nested$it$` |
| `shared.it` | `build_.package_$Shared$it$` |
| `deep.inner.it` | `build_.deep.inner.package_$it$` |
| `foo.2_13.test` | `build_.package_$FooModule$test$` |
| `foo.3.test` | `build_.package_$FooModule$test$` |
| `api-v2.it` | `build_.package_$api$minusv2$it$` |

Writing the types (Observed):

- From `build.mill`, a sub-folder module must be reached as `build.util.it`. A bare `util.it`, in `object probe` or at the top level of `build.mill`, failed: `Reference to util is ambiguous. It is both defined in class package_ and inherited subsequently in class package_`. The same held for `deep`.
- `foo("2.13").test.type` failed to parse: `',' or ']' expected, but '(' found`. A cross module's singleton type can only be written through a stable value, such as `val foo213 = foo("2.13")` in `object probe`, then `foo213.test.type`.

### 3.1 `Type.show`

Observed, from `Sel.of` in `build.mill` and in `util/package.mill`:

| Written | Where | `Type.show` |
|---|---|---|
| `core.it.type` | `build.mill` | `package_.this.core.it.type` |
| `core.type` | `build.mill` | `package_.this.core.type` |
| `build.util.it.type` | `build.mill` | `build_.package_.util.it.type` |
| `build.util.nested.it.type` | `build.mill` | `build_.package_.util.nested.it.type` |
| `shared.it.type` | `build.mill` | `package_.this.shared.it.type` |
| `build.deep.inner.it.type` | `build.mill` | `build_.package_.deep.inner.it.type` |
| `foo213.test.type` | `build.mill` | `package_.this.probe.foo213.test.type` |
| `` `api-v2`.it.type `` | `build.mill` | `package_.this.api-v2.it.type` |
| `it.type` | `util/package.mill` | `package_.this.it.type` |
| `nested.it.type` | `util/package.mill` | `package_.this.nested.it.type` |
| `build.core.it.type` | `util/package.mill` | `build_.package_.core.it.type` |

Mapping: dropping a leading `package_.this.` or `build_.package_.` and the trailing `.type` gives the selector in every case but two.

- **Ambiguous:** `package_.this.` does not say which file's `package_`. `util.it`, written as `it.type` inside `util/package.mill`, shows as `package_.this.it.type`, the same text a root module `it` would show.
- **Wrong:** the cross module shows the path of the value it was reached through, `probe.foo213.test`, and not its cross value.
- *Inferred:* `Type.show`'s text is the compiler's printer output, which the Scala 3 reference does not specify (`[macros]` does not describe it).

### 3.2 `ClassTag.runtimeClass.getName`

Observed: `Sel.classNamesOf` gave the same names as `getClass.getName` in the table above, for every module whose type could be written.

Mapping: the package after `build_` gives the folder segments, and the names after `package_$`, split at `$`, give the objects. That holds for `core.it`, `core`, `util.it`, `util.nested.it` and `deep.inner.it`. It fails for:

- **A module declared in a trait:** the class is nested in the trait, `package_$Shared$it$`, so the mapping gives `Shared.it`, not `shared.it`. Two objects extending `Shared` would share the class (*inferred*).
- **A cross module:** every cross value gives `package_$FooModule$test$`.
- **An encoded name:** `api-v2` is `api$minusv2`. `$` is both the nesting separator and part of an encoding, so decoding is ambiguous in general (*inferred*; a name holding `$` was not run).

### 3.3 The owner chain, read in a macro

Observed, from `describeType` (the type's term symbol) and `describeTerm` (the argument's symbol), which gave the same chains:

| Module | Owner chain | Selector from owners | Selector from the type's prefixes |
|---|---|---|---|
| `core.it` | `it[object] < core$[objectClass] < package_[class] < build_[package]` | `core.it` | `core.it` |
| `core` | `core[object] < package_[class] < build_[package]` | `core` | `core` |
| `util.it` (from root or from `util/package.mill`) | `it[object] < package_[class] < util[package] < build_[package]` | `util.it` | `util.it` |
| `util.nested.it` | `it[object] < nested$[objectClass] < package_[class] < util[package] < build_[package]` | `util.nested.it` | `util.nested.it` |
| `deep.inner.it` | `it[object] < package_[class] < inner[package] < deep[package] < build_[package]` | `deep.inner.it` | `deep.inner.it` |
| `api-v2.it` | `it[object] < api-v2$[objectClass] < package_[class] < build_[package]` | `api-v2.it` | `api-v2.it` |
| `shared.it` | `it[object] < Shared[trait] < package_[class] < build_[package]` | fails: owner `Shared` is not an object | `shared.it` |
| `foo213.test` | `test[object] < FooModule[trait] < package_[class] < build_[package]` | fails: owner `FooModule` is not an object | fails: prefix is `this` of `probe$` |

The owner-chain mapping takes each object class's name, stops at a class named `package_`, and prepends its package's segments after `build_`. The prefix mapping walks the singleton type's `TermRef` prefixes to a `ThisType` or `TermRef` of `package_`, then does the same. Symbol names are decoded (`api-v2`), unlike class names.

- **The owner chain fails for a module declared in a trait**, because a symbol's owner is where it is declared, not the object it is reached through. That covers `shared.it` and every cross module.
- **The prefix chain** follows the path as written, so it handles `shared.it` and `it` inside `util/package.mill` (`TermRef(ThisType(TypeRef(ThisType(TypeRef(NoPrefix(), "util")), "package_")), "it")`).
- **Neither carries a cross value.** A cross module's type has no cross value in it, and its path, where one can be written, runs through a value (`probe.foo213`).
- *Inferred:* neither reproduces `OverrideMapping.computeSegments` (`MC` line 130), which can give a module other segments at run time. Not run.

## 4. Question 2: modules as terms

### 4.1 Selectors from the argument's tree

`select(inline xs: Any*)` takes each argument's `underlyingArgument`, walks `Select` and `Ident` nodes to the `package_` object or `this` of a `package_` class, and turns `Apply(Select(q, "apply"), args)` on a `Cross` into `q[args]` when every argument is a literal. Observed:

| Written | Where | Tree | Selector |
|---|---|---|---|
| `core.it` | `build.mill` | `package_.this.core.it` | `core.it` |
| `core` | `build.mill` | `package_.this.core` | `core` |
| `build.util.it` | `build.mill` | `util.it`, with `util` owned by object `package_` | `util.it` |
| `build.util.nested.it` | `build.mill` | | `util.nested.it` |
| `shared.it` | `build.mill` | `package_.this.shared.it` | `shared.it` |
| `build.deep.inner.it` | `build.mill` | | `deep.inner.it` |
| `foo("2.13").test` | `build.mill` | `package_.this.foo.apply("2.13").test` | `foo[2.13].test` |
| `foo("3").test` | `build.mill` | | `foo[3].test` |
| `build.core.it` | `build.mill` | | `core.it` |
| `it`, `nested.it`, `build.core.it` | `util/package.mill` | `package_.this.it`, … | `util.it`, `util.nested.it`, `core.it` |
| `foo(crossValue).test` | `build.mill` | | fails: `cross value probe.this.crossValue is not a literal` |
| `foo213.test` | `build.mill` | | fails: reaches `probe.this` |

- The tree keeps the cross value, which the type loses. `foo("2.13").test`'s type is `package_.this.FooModule.test`, widened to `package_.this.FooModule#test`.
- Only literal cross values can be read at compile time. *Inferred:* the resolver form `foo().test` (`CR` line 286) gives no value to read either.
- The derived names match `renderBracketSyntax`, not `render` (§ 2).

### 4.2 A macro whose expansion asks Mill

`segmentsOf` expands each argument `m` to `m.moduleSegments.render + " / " + m.moduleSegments.renderBracketSyntax`. Observed:

- It gave `core.it`, `util.it`, `shared.it` and `deep.inner.it`, and `foo.2_13.test / foo[2.13].test` for `foo("2.13").test`, `foo(crossValue).test` and `foo213.test` alike.
- It rejected a non-module argument at compile time: `segmentsOf(core.it, "core.it")` failed with `not a mill.api.Module`, at the string.
- The consumer's `build_/package_$probe$.class` calls `moduleSegments` and `mill/api/daemon/Segments.renderBracketSyntax` directly (`javap -c`). It holds no reference to `probesel`: the expansions of `of` and `select` are string literals, and `segmentsOf`'s is the build's own code.

### 4.3 The two forms compared

| | Type tuple, `select[(A, B)]` | Terms, `select(a, b)` |
|---|---|---|
| The build author writes | `select[(core.it.type, build.util.it.type)]` | `select(core.it, build.util.it)` |
| A sub-folder module, from `build.mill` | `build.util.it.type` | `build.util.it` |
| A cross module | only through a stable `val`, and then without its cross value (§ 3) | `foo("2.13").test`; a literal cross value derives at compile time (§ 4.1), any value at the build's run time (§ 4.2) |
| A module declared in a trait | from the type's prefixes, not its owners or class (§ 3.3) | from the tree (§ 4.1) |
| A misspelt module | compile error (*inferred*: name resolution) | compile error (*inferred*) |
| A non-module | `Cannot prove that Tuple.Union[(package_.this.core.it.type, String)] <:< mill.api.Module.` (`selectBounded`); `scala.Predef.String is not a mill.api.Module` (`selectChecked`) | `not a mill.api.Module` (`segmentsOf`), from the macro's own check |

All Observed except where marked.

## 5. Question 3: a bound against `mill.api.Module`

### 5.1 Where the bound can sit, and what bytecode it leaves

- `Tuple.Union[T] <: mill.api.Module` cannot be a type parameter's bound: a bound constrains the parameter itself. It can be written as evidence, `(using Tuple.Union[T] <:< mill.api.Module)`, or checked inside a macro (*inferred* from Scala's syntax; both forms compiled and rejected a `String`, § 4.3).
- `javap -p` on `probesel.Sel$` and `probesel.Sel` listed no method for `single`, `of`, `classNamesOf`, `describeType`, `describeTerm`, `select`, `selectBounded`, `singleBounded`, `selectChecked` or `segmentsOf` (Observed). Inline methods are not emitted, so their bounds and `using` parameters exist only in TASTy. `[inline]` states that inline methods are "effectively final" and that inlining is guaranteed at the point of use; it does not state that they are not emitted.
- The macro implementations' descriptors name only `scala.quoted.Expr`, `Type` and `Quotes` (Observed). `selectCheckedImpl[T <: Tuple]` erases to `<T extends scala.Product>`.
- `TypeRepr.of[mill.api.Module]`, the pattern `'{ $m: mill.api.Module }` and the quote `'{ $m.moduleSegments.render }` appear in `Sel$`'s constant pool only as `ldc` of pickled TASTy strings, with no `Class` entry for `mill/api/Module` (Observed, `javap -v -p`).
- `plainBounded[T <: mill.api.Module](t: T)` is the only member that put `mill/api/Module` into the constant pool: descriptor `(Lmill/api/Module;)Ljava/lang/String;`, signature `<T::Lmill/api/Module;>(TT;)Ljava/lang/String;`, and an `invokeinterface` on `mill/api/Module.toString` (Observed).

### 5.2 Loading the object on a classpath without Mill

- **With `plainBounded` in `Sel`:** compiling `sel.test`, whose suite expands `Sel.of` and `Sel.classNamesOf` on non-Mill types, failed with `java.lang.NoClassDefFoundError: mill/api/Module` (Observed). The trace runs `java.lang.Class.getDeclaredMethods0` ← `java.lang.Class.getMethod` ← `dotty.tools.dotc.quoted.Interpreter.getMethod(Interpreter.scala:219)` ← `Interpreter.interpretedStaticMethodCall(Interpreter.scala:171)` ← `dotty.tools.dotc.transform.Splicer$.splice`. The compiler calls a macro implementation by reflection on its object's class, and `getMethod` resolves every declared method's descriptor. `[macros]` requires the splice to call "a compiled static method" and says the compiler executes the macro, without naming the reflection.
- **With `plainBounded` moved to `object PlainBounded`:** `sel.test` compiled, and these passed (Observed):
  - `Class.forName("mill.api.Module")` gave `ClassNotFoundException`, so the classpath held no Mill `Module`;
  - `Sel.fromStrings("core.it", "util.it")` returned `List(core.it, util.it)`, loading `Sel$`;
  - `Sel.of[(String, Option[Int])]` returned `List(java.lang.String, scala.Option[scala.Int])`, and `classNamesOf` returned `List(java.lang.String, scala.Option)`;
  - `Builder(Nil).add("core.it")` worked;
  - `Sel.getClass.getDeclaredMethods` succeeded, listing the macro implementations and helpers.
- **`PlainBounded` itself:** `Class.forName("probesel.PlainBounded$")` and initialising the object succeeded. `PlainBounded.getClass.getDeclaredMethods` threw `java.lang.NoClassDefFoundError: mill/api/Module`, which `Try` does not catch, and the suite aborted (Observed).
- *Inferred:* `plugin.test` compiles against Mill, so the compile-time crash would not occur there, but `getDeclaredMethods` on `PlainBounded$` would still throw at its run time. A test there can compile a call to a method bounded by `mill.api.Module`, but cannot run it, since it has no Mill module to pass. Its tests could run only the parts that take strings.

### 5.3 What references Mill at run time

| Construct | Mill in the declaring class's bytecode | Effect on a classpath without Mill |
|---|---|---|
| Bound or `using` evidence on an `inline` method | no: the method is not emitted | none at run time; on a compile classpath without the bound's type, a call to any overload of the method's name fails to compile (§ 7.2) |
| `TypeRepr.of[mill.api.Module]`, a quote or a quoted pattern in a macro implementation | only inside a pickled TASTy string | none |
| A macro's expansion naming Mill, as `segmentsOf`'s | in the build's class, which has Mill | none in the plugin |
| A non-inline method whose signature names a Mill type | yes: descriptor and signature | `getMethod`/`getDeclaredMethods` on its class throw `NoClassDefFoundError`; in the object holding macro implementations, on a compile classpath without Mill, every macro of that object fails to expand |
| A method body calling a Mill type | yes: a `Class` or `Methodref` constant | *inferred:* `NoClassDefFoundError` when the call runs |

All Observed except where marked. `plugin.test` compiles against Mill and os-lib and runs without Mill, so only the run-time effects apply to it (*inferred*).

## 6. What was not run or not determined

- Linux and macOS.
- A cross module with more than one cross value per segment, `Cross.Module2`, or the resolver form `foo().test`.
- A module whose segments `OverrideMapping.computeSegments` changes.
- A module name holding `$`, and modules from `.mill.yaml` files, script modules and `ExternalModule`s.
- The test command given a selector in `render` form (`foo.2_13.test`) beside `renderBracketSyntax` form; only `mill resolve` was run.
- The builder's macros and overloads inside the real plugin, and a `plugin.test` run. The probes mirrored its run-time classpath, except that they did not run with os-lib, which `plugin.test` does. Only `aCompileMill` (§ 7.1) mirrored its compile classpath, which adds `mill-libs`. The overload probe's tests used `org.scalatest::scalatest:3.2.19`, not the fork.
- Whether Scala versions other than `3.9.0` emit inline methods, or resolve overloads with an absent parameter type as `3.9.0` does.
- An entry point nested in another object, as `Scalatest.Consolidation` is, for the arrangements of § 7.3; the probe's entry points were top-level objects.
- The compiler's error for a build author who gives an inline form a value of the wrong type under § 7.3's arrangements B, C and D, beyond the one case in § 7.3.

## 7. Question 4: overloaded inline forms on a compile classpath without their types

### 7.1 What was run

Two further throwaway Mill `1.3.1` builds, outside the repository and not committed, run with `mill-plugin/mill.bat` and `--no-daemon --ticker false`.

- **The library build.** Module `lib`, Scala `3.9.0`, `ScalacOptions.all` from `mill-plugin/build.mill`, compile-only on `com.lihaoyi::mill-libs:1.3.1`, which brings `mill.javalib.TestModule` and os-lib. It holds `sealed trait Fmt` with `case object J`, and five variants, each in its own package with an `object Entry` (the entry point) and a `final class Builder(selectors, files)` (the builder):

  | Variant | The `String` forms | The inline forms |
  |---|---|---|
  | A | `select(first: String, rest: String*)` on `Entry` and `Builder`; `f(fmt, path: String)` on `Entry` and `Builder`; `f(fmt)`, `fileReporter(path: String, fmt)` on `Builder` | same-name overloads beside them: `inline def select(first: TestModule, rest: TestModule*)`, `inline def f(fmt, path: os.Path)`, `inline def f(fmt, path: os.SubPath)`, `inline def fileReporter(path: os.Path, fmt)` and `os.SubPath` |
  | B | as A, without `Entry.f` and `Builder.f(fmt)` | on the same types, named `selectModules`, `fAt` and `fileReporterAt` |
  | C | as B | same-name `inline` extension methods on `Entry.type` and `Builder`, in a separate `object MillSyntax` |
  | D | as B, with `select` declared in `class EntryBase` and `object Entry extends EntryBase` | same-name `inline` extension methods in `object EntryBase` (on `EntryBase`) and `object Builder` (on `Builder`) |
  | E | as B | `object Modules` with `inline def select(first: TestModule, rest: TestModule*)` and `inline def path(p: os.Path): String` and `os.SubPath` overload |

  Each inline form passes `moduleSegments.render`, or the path's `toString`, to the `String` form.
- **The library's tests.** Twelve `ScalaTests` modules with `TestModule.ScalaTest`, each depending only on `org.scalatest::scalatest:3.2.19` and `mill-core-api-daemon:1.3.1`. Unlike `plugin.test`, they do not run with os-lib, and do not compile against `mill-libs`. One module per call, so that each compile error is separate. One module, `aCompileMill`, also has `compileMvnDeps` of `mill-libs:1.3.1`, as `plugin.test` has (`mill-plugin/build.mill`, `object test`). Each module was run with `testForked`.
- **The consumer build.** `lib` published with `publishM2Local` to a scratch Maven repository. A Mill `1.3.1` build with header `//| repositories:` naming it and `//| mvnDeps: [probeovl::probeovl:0.1]`, two `JavaModule`s each with `object it extends JavaTests, TestModule.Junit4`, and a command `check.show` that builds a value with every form of every variant and prints it. Once more with variant C's import removed. `javap -c -p` on the consumer's `build_/package_$check$.class`.

### 7.2 Overloads beside the `String` forms (variant A)

Observed:

| The test calls | Result |
|---|---|
| `Entry.select("core.it")` (object) | `Cannot resolve reference to type mill.javalib.type.TestModule.` |
| `Entry.f(J, "reports/x.json")` (object) | `Cannot resolve reference to type os.type.SubPath.` |
| `new Builder(Nil, Nil).select("core.it")` (class) | `Cannot resolve reference to type mill.javalib.type.TestModule.` |
| `new Builder(Nil, Nil).f(J, "reports/x.json")` (class) | `Cannot resolve reference to type os.type.SubPath.` |
| `new Builder(Nil, Nil).fileReporter("x.json", J)` (class) | `Cannot resolve reference to type os.type.SubPath.` |
| `new Builder(Nil, Nil).f(J)`, beside two-parameter inline overloads (class) | `Cannot resolve reference to type os.type.SubPath.` |
| `new Builder(List("x"), Nil).selectors`, and `getDeclaredMethods` on `Entry$` and `Builder` | compiled and passed; the methods listed were the `String` forms only |

- Each error is a compile error at the method name, followed by `The classfile defining the type might be missing from the classpath.` The `os` errors name `os.SubPath`, not `os.Path`, the first-declared overload.
- **Overload resolution needs the absent classes; reading the object's TASTy does not.** A call to a name that has no inline overload, on the same object or class, compiled and ran (the last row, and variant B in § 7.3, whose classes also hold inline methods naming `TestModule` and `os.Path`).
- **The object and the class behave the same.** The entry point's `select` and `f` failed as the builder's did.
- **Arity does not help.** `f(J)` failed although no inline overload takes one parameter.
- *Inferred:* the error comes at compile time, so it cannot be caught in a test, and every test in the module fails to compile with it.

### 7.3 Arrangements that work

Observed: under the classpath of § 7.2, a test calling `Entry.select("core.it").select("util.it").f(J, "reports/x.json").fileReporter("x.json", J)` compiled and passed for variants B, C, D and E, and `getDeclaredMethods` on `Entry$` and `Builder` succeeded. Variant A passed the same test in `aCompileMill`. `Class.forName` of `mill.javalib.TestModule` and `os.Path` failed in every module, so neither class was on the run-time classpath.

Observed: in the consumer build, every form of every variant compiled and gave the expected value, such as `Builder(List(core.it, util.it, z), List(J <workspace>\reports\abs.json, J reports/sub.json, J s.json, ...))` for variant D. Of the library's members, the consumer's class calls only the `String` forms. It calls `moduleSegments` and `Segments.render` itself, and no member of `MillSyntax$`, `Builder$`, `EntryBase$` or `Modules$`: the extension methods are inlined.

| Arrangement | What the build author writes | Cost |
|---|---|---|
| A, with `mill-libs` in the test module's `compileMvnDeps`; `plugin.test`'s arrangement | `select(core.it)`, `.f(J, path)`, `.fileReporter(path, J)` | None to the build author. The test module's compile classpath gains Mill and os-lib, so a test naming a Mill type, or an os-lib type where the test module does not run with os-lib, compiles and fails only at run time, with `NoClassDefFoundError` (*inferred* from § 5.3). `plugin.test` runs with os-lib, so there only a Mill type fails this way (`.docs/learnings/mill-build-tooling.md`, the learning of 2026-11-27). |
| B: distinct names | `selectModules(core.it)`, `.fAt(J, path)`, `.fileReporterAt(path, J)`, beside `select("core.it")`, `.f(J, "x")`, `.fileReporter("x", J)` | A second name for each method. A module or `os` path passed to the `String` name is a type error, not a call of the other name. |
| C: same-name extension methods in a separate object | `import probe.c.MillSyntax.*`, then the same names as A | One import per file that uses the inline forms. Without it, `select(core.it)` failed with `Found: package_.this.core.it.type` / `Required: String`, which does not name the import. |
| D: same-name extension methods in the receiver's companion | the same names as A, with no import | None observed to the build author. The entry point must extend a class whose companion holds its extension methods, and the builder's companion holds the builder's. Each companion must declare no non-inline member that names a Mill or os-lib type (§ 5.2). |
| E: a separate object holding the inline forms | `Modules.select(core.it)`, `.f(J, Modules.path(p))` | A second entry point, and a wrapping call for each `os` path. |

- **Same-name extension methods are tried when the member's application fails** (Observed: variants C and D, where `Entry` and `Builder` have a member `select` taking `String`). `[ext]` describes the rewriting only for "a selection `e.m[Ts]` where `m` is not a member of `e`", and is silent on a member whose application fails.
- **An extension method in the companion of a class the receiver's type extends is found without an import** (Observed: variant D's `Entry.select(core.it)`, with the extension method in `object EntryBase`). `[ext]` names "the implicit scope of the type of `r`" as one place an extension method is found.
- **A call to a `String` form does not reach the extension methods** (Observed: the tests of C and D compiled without `TestModule` and `os` on the classpath). *Inferred:* the compiler tries them only after the member's application fails, so a test can call the `String` forms of C and D but not the inline forms.
