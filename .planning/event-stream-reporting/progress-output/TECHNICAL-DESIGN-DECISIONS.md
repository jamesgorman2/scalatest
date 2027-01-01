# Decisions of the "Progress output on Mill's console" technical design

The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## Progress output is a function of the consolidated test result state, which the plugin reads at most once every 100 ms, and not a count kept as events arrive.

**Alternatives**

- A count that each event updates costs almost nothing, and needs no read of the state. It is a second definition of what a suite or test came to. It must repeat the library's rules for attribution, for suites that the end of a run aborts and for a lost test event log, and a mistake in any of them makes the last progress line differ from the summary line.
- Reading the state after every event writes each change at once, but makes the cost of a run grow with the square of its tests. At 20,000 tests, one read takes about 97 ms.
- A call from the library at each change avoids looking when nothing has changed. The library returns the same state where nothing has changed, so a look already costs almost nothing, and the call would run under the consolidation's lock or need a thread to leave it.

**Reasoning** The summary line and the last progress line must be equal. They are equal by construction where one function makes both from one state. The delay of 100 ms cannot be seen, because Mill redraws its prompt at the same rate.

**Costs** A change is written up to 100 ms and one read late. With 20,000 tests in open runs, a terminal or a terse file would hold the consolidation's lock for about half of the time, which would delay the reading of event logs but not the tests. Results that end within one look are put in order by their end times, not by their arrival.

**Settled by** [Plan: Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/514).

**See** [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) § Plugin: when progress is written.

---
