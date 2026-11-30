package org.scalatest.mill.filesystem

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.EventLogFile
import org.scalatest.mill.TemporaryFolder

@FileSystemTest
final class EventLogFileSpec extends AnyFreeSpec with should.Matchers {

  private def append(path: Path, text: String): Unit =
    Files.write(path, text.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND)

  private def textOf(bytes: Array[Byte]): String = new String(bytes, StandardCharsets.UTF_8)

  "An event log file at a path" - {
    "exists once the file is written, reads nothing at its end, then reads what is appended" in {
      TemporaryFolder.within("event-log-file") { folder =>
        val path = folder.resolve("events.jsonl")
        val file = EventLogFile.at(path)
        file.exists shouldBe false
        append(path, "first\n")
        file.exists shouldBe true
        val input = file.open()
        try {
          textOf(input.readAvailable()) shouldBe "first\n"
          input.readAvailable() shouldBe empty
          append(path, "second\n")
          textOf(input.readAvailable()) shouldBe "second\n"
        } finally {
          input.close()
        }
      }
    }
  }
}
