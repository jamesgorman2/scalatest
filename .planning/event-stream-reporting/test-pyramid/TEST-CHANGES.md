# Test changes

## Summary

This is the work list of [SPECIFICATION.md](SPECIFICATION.md). Each entry names a test or production unit in scope, what is wrong with it, and its end state under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules. Every in-scope finding of the four analyses that [SPECIFICATION.md](SPECIFICATION.md) § Spec documents lists has an entry, or is listed, in the part that covers it, as needing no entry.

## Parts

Take these steps in this order. An entry's **Depends on** may name an entry in its own part or in an earlier part.

1. Time the full `test-all` run at the commit before the feature's first change, as [SPECIFICATION.md](SPECIFICATION.md) § Success metrics R-004 states.
2. [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) - the emitter and the launchers, in the projects that [SPECIFICATION.md](SPECIFICATION.md) § Scope lists for them. Entry ids `EM-nnn`.
3. [TEST-CHANGES-CONSOLIDATION.md](TEST-CHANGES-CONSOLIDATION.md) - the consolidation library (`dotty/consolidation/`). Entry ids `CO-nnn`.
4. [TEST-CHANGES-MILL-PLUGIN.md](TEST-CHANGES-MILL-PLUGIN.md) - the Mill plugin (`mill-plugin/plugin/`). Entry ids `MP-nnn`.
5. Time the full `test-all` run at the feature's last change, on the machine that step 1 used. Report both times on the feature issue, each with its commit, as [SPECIFICATION.md](SPECIFICATION.md) § Success metrics R-005 states.

## Entry format

Each part is a list of entries. An entry comes after every entry it depends on. Entries are grouped under `##` headings by production unit or seam, so that one task can take one group or a few groups.

Each entry is a `###` heading with its id (`EM-nnn`, `CO-nnn` or `MP-nnn`) and a short title, then these fields:

- **Subject** - the test (file, and scenario or test name) or the production unit (path and symbol). A Subject never gives a line number.
- **Problem** - each of the problems below that applies, then the specifics that show it. Where an analysis is wrong on reading the code, the entry follows the code and says so here.
  - *duplicate* - another test asserts the same rule.
  - *out of place* - the test is out of process where it could be in process, or is in process but not at its narrowest in-memory location.
  - *missing* - a decision, edge case or branch has no in-process test.
  - *no seam* - an in-process test cannot reach the production code.
  - *repeated setup* - the test repeats setup or a command run that another test already pays for.
  - *programmer test as BDD* - a BDD scenario asserts internals that no reader of its feature cares about.
  - *wrong wording* - a BDD scenario or its Feature holds an essential error, as [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5, defines it.
  - *rule held by the types* - the test asserts a rule through code that no caller outside the unit can call, and the production code's public types already enforce that rule.
  - *none* - the test is a member of the target set as it stands.
- **End state** - one of the end states below, with its details.
  - *delete* - names the remaining test that asserts the rule, or, for a rule held by the types, the type that holds it.
  - *move* - names the in-memory location: the class or seam that the automation drives. A BDD scenario's wording is unchanged.
  - *add* - a solitary or sociable unit test, and the decisions, edge cases or branches it covers.
  - *refactor* - the seam to create, citing R1-R10 of `../research/integration-test-redundancy.md` § 6 where one applies.
  - *convert* - a BDD scenario becomes a non-BDD unit test.
  - *reword* - the new wording of a Feature name, scenario title or step, or of each scenario that a scenario stating two rules splits into. The new wording states what each scenario checks. Only an essential error is reworded, as [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5, states.
  - *share setup* - the shared build or lazily shared result the test uses.
  - *keep out-of-process* - the test is a member of the target set, with any extension that `../research/integration-test-redundancy.md` § 5 gives it, less each check whose rule another test asserts. Where the entry leaves out a check of the extension, it names the test that asserts that check's rule.
- **Depends on** - entry ids, where the entry has any.
- **Source** - the analysis section or row the entry comes from, by path and section.

One entry may cover several tests with the same problem and end state, where it lists them all. An entry cites the analyses' reasoning and does not restate it.
