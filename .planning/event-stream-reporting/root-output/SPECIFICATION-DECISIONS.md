# Decisions: Root output

Decisions behind `SPECIFICATION.md`, oldest first.

## A task's output is captured against the one selected test module whose tests depend on the task, and otherwise against the root.

**Alternatives**

- Capturing a task's output against the module that defines it is stable whatever the selection, but captures most production compile output against the root, including the compile errors that stop a module's tests.

**Reasoning** A selected test module's tests depend on its production module's compile, so that compile's output, and its errors above all, explains the test module's result. Capturing it against the test module puts it on the most specific node that the output can be tied to. Where several selected test modules depend on the task, or none do, no one module explains it, and the root is the most specific node.

**Costs** The same task's output is captured against a module in one selection and against the root in another. The plugin must work out which selected test modules' tests depend on each task.

**Settled by** [Root output](https://github.com/jamesgorman2/scalatest/issues/368).

---
