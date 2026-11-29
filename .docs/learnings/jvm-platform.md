---
kind: jvm-platform
description: How JDK APIs, Scala source text and checked-out files behave differently by operating system, especially on Windows. Read before sharing a file or stream between processes, creating a symbolic link in a test, or comparing, searching or editing multi-line text.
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
