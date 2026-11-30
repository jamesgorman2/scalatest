package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private[mill] final class InMemoryEventLogFile private (opensThatFail: Int) extends EventLogFile {

  val name: String = s"in-memory event log ${InMemoryEventLogFile.created.incrementAndGet()}"

  private val content = new ByteArrayOutputStream
  private val failedOpens = new AtomicLong(0)

  def exists: Boolean = synchronized(content.size > 0)

  def append(text: String): Unit = synchronized(content.write(text.getBytes(StandardCharsets.UTF_8)))

  def open(): EventLogInput =
    if (failedOpens.getAndIncrement() < opensThatFail)
      throw new FileNotFoundException(s"$name (The process cannot access the file because it is being used by another process)")
    else
      new Input

  private def bytesFrom(offset: Int): Array[Byte] = synchronized(content.toByteArray.drop(offset))

  private final class Input extends EventLogInput {

    private var offset = 0

    def readAvailable(): Array[Byte] = {
      val bytes = bytesFrom(offset)
      offset += bytes.length
      bytes
    }

    def close(): Unit = ()
  }
}

private[mill] object InMemoryEventLogFile {

  private val created = new AtomicInteger(0)

  def apply(): InMemoryEventLogFile = new InMemoryEventLogFile(opensThatFail = 0)

  def openingAfterFailures(failures: Int): InMemoryEventLogFile = new InMemoryEventLogFile(opensThatFail = failures)

  def neverOpening(): InMemoryEventLogFile = new InMemoryEventLogFile(opensThatFail = Int.MaxValue)
}
