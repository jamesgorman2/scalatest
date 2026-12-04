package org.scalatest.mill

import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class UnlockedPrintStreamSpec extends AnyWordSpec with should.Matchers {

  private final class RecordingStream extends OutputStream {

    @volatile var writes: Vector[String] = Vector.empty

    override def write(byte: Int): Unit = write(Array(byte.toByte), 0, 1)

    override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = writes :+= new String(bytes, offset, length, StandardCharsets.UTF_8)
  }

  private def printingTo(target: OutputStream): UnlockedPrintStream = new UnlockedPrintStream(target, StandardCharsets.UTF_8)

  "An unlocked print stream" when {
    "a line is printed" should {
      "write the text and the line separator in one write" in {
        val target = new RecordingStream
        printingTo(target).println("résumé")
        target.writes shouldBe Seq("résumé" + System.lineSeparator())
      }
    }

    "a value that is not text is printed" should {
      "write the value's text" in {
        val target = new RecordingStream
        printingTo(target).print(42)
        target.writes shouldBe Seq("42")
      }
    }

    "formatted text is printed" should {
      "write the formatted text in one write" in {
        val target = new RecordingStream
        printingTo(target).printf("%s of %d", "one", 2)
        target.writes shouldBe Seq("one of 2")
      }
    }

    "another thread prints while a write reaches the stream under it" should {
      "let that thread print" in {
        val otherPrinterPrinted = new AtomicBoolean(false)
        var otherPrinterPrintedDuringTheWrite = false
        lazy val otherPrinter: Thread = new Thread(() => {
          printStream.print("closing")
          otherPrinterPrinted.set(true)
        })
        lazy val printStream: UnlockedPrintStream = printingTo(new OutputStream {
          private var firstWrite = true

          override def write(byte: Int): Unit = ()

          override def write(bytes: Array[Byte], offset: Int, length: Int): Unit =
            if (firstWrite) {
              firstWrite = false
              otherPrinter.start()
              otherPrinter.join(TimeUnit.SECONDS.toMillis(10))
              otherPrinterPrintedDuringTheWrite = otherPrinterPrinted.get
            }
        })
        printStream.println("starting")
        otherPrinterPrintedDuringTheWrite shouldBe true
      }
    }
  }
}
