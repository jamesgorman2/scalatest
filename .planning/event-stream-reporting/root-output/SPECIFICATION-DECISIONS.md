# Decisions: Root output

Decisions behind `SPECIFICATION.md`, oldest first.

## A task's output is captured against the one selected test module whose tests depend on the task, and otherwise against the root.

**Alternatives** Capturing a task's output against the module that defines it puts most production compile output on the root, because a production module is never a selected test module.

**Reasoning** A selected test module's tests depend on its production module's compile, so that compile's output, and its errors above all, explains the test module's result. Capturing it against the test module puts it on the most specific node that the output can be tied to. Where several selected test modules depend on the task, or none do, no one module explains it, and the root is the most specific node.

**Costs** The same task's output is captured against a module in one selection and against the root in another. The plugin must work out which selected test modules' tests depend on each task.

**Settled by** [Root output](https://github.com/jamesgorman2/scalatest/issues/368).

---

## Mill's lines reporting that a task of a nested evaluation failed are withheld from Mill's console and not captured.

**Alternatives**

- Capturing each line against the task's node repeats the failure that the test command already attaches to the module. That failure names the same task and adds its error.
- Leaving each line on Mill's console puts it among Mill's progress lines and outside the consolidated output, which the specification exists to stop.

**Reasoning** Each line reports only that a named task failed. The test command attaches a failure to the module whose check or tests the failed task stopped. That failure names the task and holds its error, so dropping Mill's line loses nothing that the consolidated output does not already hold. `../SPECIFICATION.md` R-050a and R-097a both except this line, from the Mill output that the test command leaves unchanged and from the output that it captures.

**Costs** A task that writes the exact text of Mill's line itself loses that line. A reader of Mill's console no longer sees which task failed until the consolidated output is written.

**Settled by** [Mill's per-task failure lines in the nested evaluation](https://github.com/jamesgorman2/scalatest/issues/371).

**See** `research/mill-task-failure-lines.md` § 2, § 3.

---
