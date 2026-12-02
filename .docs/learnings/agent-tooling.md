---
kind: agent-tooling
description: How the agent's own tools, such as the Bash, PowerShell and Agent tools, behave differently from what was requested. Read before running a long command, relying on a tool's report of how long a command took, or dispatching an agent into a worktree.
---

<learning>
date: 2026-11-27
---
On Windows, the Bash tool moves a command to the background after about 180 s, even when the call does not set `run_in_background`. The tool's report then gives no reliable duration for the command.

To time a long run, such as a full test run, print the start and end times inside the command itself (`date +%T; <command>; date +%T`) and read them from its output.
</learning>

<learning>
date: 2026-12-02
---
An `Agent` call with `isolation: "worktree"` creates its worktree branch from the default branch (`main`), not from the branch checked out in the session. An agent that works there unprompted builds on the wrong base, and its branch does not merge back cleanly.

In the prompt of a worktree agent, name the commit it must start from, and have it run `git reset --hard <commit>` in its worktree before any other step.
</learning>
