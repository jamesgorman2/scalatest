package org.scalatest.mill.eventlog

import java.nio.charset.StandardCharsets
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest

@FilesystemTest
final class EventLogFileSpec extends AnyFreeSpec with should.Matchers {

  private def append(path: os.Path, text: String): Unit = os.write.append(path, text)

  private def textOf(bytes: Array[Byte]): String = new String(bytes, StandardCharsets.UTF_8)

  "An event log file at a path" - {
    "exists once the file is written, reads nothing at its end, then reads what is appended" in {
      TemporaryFolder.within("event-log-file") { folder =>
        val path = folder / "events.jsonl"
        val file = EventLogFile(path)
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
