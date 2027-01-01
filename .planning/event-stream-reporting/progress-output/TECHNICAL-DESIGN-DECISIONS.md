# Decisions of the "Progress output on Mill's console" technical design

The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## Progress output is a function of the consolidated test result state, and not a count kept as events arrive.

**Alternatives**

- A count that each event updates does not need a read of the state, but has to repeat the library's rules for attribution, for suites that the end of a run aborts and for a lost test event log.

**Reasoning** Progress output and the summary line must give the same counts for the same state. One function makes both lines, so no test has to compare two sets of rules.

**Costs** One event makes the library build the suites of its whole run again at the next read, so the cost of a read grows with the tests in the open runs.

**Settled by** [Plan: Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/514).

**See** [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) § Library: the counts line.

---

## The plugin looks at the consolidated test result state at intervals, and is not told when the state changes.

**Alternatives**

- Reading the state after every event writes each change at once, but makes the cost of a run grow with the square of its tests.
- A call from the library at each change avoids a look when nothing has changed, but either runs under the consolidation's lock or needs another thread to run outside that lock.

**Reasoning** A look costs almost nothing where nothing has changed, because the library returns the state that it built last. The gap between two looks grows with the length of the last look, which limits how long the looks hold the consolidation's lock, whatever the number of tests.

**Costs** A change is written one gap and one look late, which takes seconds where one run holds 100,000 tests. Results that end within one look are put in order by their end times, and not by their arrival.

**Settled by** [Plan: Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/514).

**See** [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) § Plugin: when progress is written.

---
