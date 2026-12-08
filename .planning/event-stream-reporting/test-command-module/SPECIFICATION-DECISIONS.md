# Decisions: a module that sets a test command's arguments

Decisions behind `SPECIFICATION.md`, oldest first.

## A build gives a test command module its arguments as one typed value with one field for each kind of argument, not as the test command's own argument list.

**Alternatives**

- One `Seq[String]` in the test command's own syntax, read by the test command's own parser, lets a build set each argument a later feature adds without a new field, but the build must place each `--` that separates class globs from framework arguments, which reads poorly in a build.
- One untyped `Seq[String]` for each kind of argument separates the kinds, but still leaves the build to write each value in the test command's string syntax.

**Reasoning** A test command module's arguments are the build author's API. A field for each kind of argument names what each value is, so the build reads without the positions of `--`.

**Costs** Each kind of argument that a later feature adds to the test command, such as `--halt-on-failure`, needs a new field before a test command module can set it.

**Settled by** [A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/431).

---
