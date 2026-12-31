---
kind: jvm-platform
description: How JDK APIs, Scala source text, checked-out files and files other processes hold open behave differently by operating system, especially on Windows. Read before sharing a file or stream between processes, creating a symbolic link in a test, identifying a process by its start time, comparing, searching or editing multi-line text, or reading a run's log files.
---

<learning>
date: 2026-11-14
---
On Windows, opening a file with `java.io.FileInputStream` just after another process wrote it with `Files.write` and moved it into place with `Files.move(..., ATOMIC_MOVE)` can fail for a moment with `FileNotFoundException: ... (The process cannot access the file because it is being used by another process)`, though `Files.exists` already returned true. It is intermittent: about one open in sixty under parallel load.

A reader that waits for such a file to appear must retry the open on `FileNotFoundException`, a bounded number of times at its poll interval, rather than fail on the first.
</learning>

<learning>
date: 2026-11-18
---
On Windows, `java.nio.file.Files.createSymbolicLink` throws `FileSystemException: … A required privilege is not held by the client` unless the user holds `SeCreateSymbolicLinkPrivilege` or Developer Mode is on. A test that plants a link therefore cannot run on a typical Windows development machine.

Catch the `IOException` from creating the link and cancel the test, rather than fail it. Such a test then runs only where links can be created, such as Linux CI, so do not take a local Windows pass as evidence for it.
</learning>

<learning>
date: 2026-11-29
---
Where git checks files out with native line endings (a `text` or `text=auto` attribute in `.gitattributes`, or `core.autocrlf=true`), a checked-out text file ends its lines in `\r\n` on Windows and `\n` elsewhere. Multi-line text in a test can come from three sources:

- a fixture or resource file the test reads or edits, which ends its lines as checked out;
- a Scala triple-quoted string literal, which takes its line endings from its `.scala` file's bytes (`stripMargin` keeps the `\r`);
- text joined with `"\n"` in code, which ends its lines in `\n` everywhere.

Comparing, searching or replacing text from one source within text from another therefore fails on Windows only.

- Build multi-line text in code from lines joined with `"\n"`, never from a literal.
- Before comparing or searching text read from a checked-out file, replace each `\r\n` in it with `\n`, or compare `linesIterator` on both sides.
- When writing an edited file back, write it with the line ending it was read with, so that a byte comparison with the checked-out original still holds.
</learning>

<learning>
date: 2026-11-30
---
On Windows, `test-all.ps1` cannot write `test-all-logs/summary.txt` while another process, such as an IDE with the file open, holds it. Each `Set-Content` and `Add-Content` to it fails with "The process cannot access the file ... because it is being used by another process.", but the run carries on. The file then keeps an earlier run's exit codes, and the script's closing `Get-Content` prints those stale codes, which can show a failed stage when every stage passed.

- Before a run whose result matters, close `test-all-logs/summary.txt` in any editor or IDE.
- If the write errors appear, take each stage's exit code from the `EXIT` lines the script printed during the run and from the fresh per-stage logs in `test-all-logs/`, not from `summary.txt`.
</learning>

<learning>
date: 2026-12-31
---
On Linux, two JVMs can report different values of `ProcessHandle.info.startInstant` for the same process. A JVM calculates the value by adding the process's start, counted from boot, to the boot time in `/proc/stat` (`btime`). Each JVM reads `btime` once and keeps it. A step of the system clock changes `btime`, so a JVM that starts after the step calculates a different start time.

A check that compares start times exactly, to find out if a PID still belongs to the same process, can therefore report a live process as dead. Mill 1.3.1's `PidLock` makes such a check too, so Mill's launcher can wait forever for a daemon that is alive. Under WSL 2, `btime` can move by a second or more each minute, always in the same direction. The difference between a long-lived JVM, such as Mill's daemon, and a new one then has no limit.

- Do not decide that a process has exited from start times that two JVMs read, and do not add a tolerance: the difference can exceed any fixed one. Treat a live PID as the process until another signal, such as the end of the call that started it, says that it has ended. Compare start times only then, to detect a reused PID.
- If tests that watch processes fail on Linux because a process is reported as dead, read `btime` several times over a minute before you look for a fault in the change. If it changes, run the tests in their own mount namespace (`unshare -r -m`) with a copy of `/proc/stat` bound over `/proc/stat`. Say so in the test evidence.
</learning>
