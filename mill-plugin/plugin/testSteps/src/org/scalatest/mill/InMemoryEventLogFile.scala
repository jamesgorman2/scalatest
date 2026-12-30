package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import org.scalatest.mill.eventlog.EventLogFile
import org.scalatest.mill.eventlog.EventLogInput

private[mill] final class InMemoryEventLogFile private (opensThatFail: Int) extends EventLogFile {

  val name: String = s"in-memory event log ${InMemoryEventLogFile.instancesCreated.incrementAndGet()}"

  private val content = new ByteArrayOutputStream
  private var written = false
  private val failedOpens = new AtomicLong(0)
  private var thrownOnOpen = Option.empty[Throwable]

  def exists: Boolean = synchronized(written)

  def text: String = synchronized(content.toString(StandardCharsets.UTF_8))

  def append(text: String): Unit =
    synchronized {
      content.write(text.getBytes(StandardCharsets.UTF_8))
      written = true
    }

  def throwOnOpen(thrown: Throwable): Unit = synchronized { thrownOnOpen = Some(thrown) }

  def open(): EventLogInput = {
    synchronized(thrownOnOpen).foreach(throw _)
    if (failedOpens.getAndIncrement() < opensThatFail)
      throw new FileNotFoundException(s"$name (The process cannot access the file because it is being used by another process)")
    else
      new Input
  }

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

  private val instancesCreated = new AtomicInteger(0)

  def apply(): InMemoryEventLogFile = new InMemoryEventLogFile(opensThatFail = 0)

  def holding(text: String): InMemoryEventLogFile = withContent(new InMemoryEventLogFile(opensThatFail = 0), text)

  def openingAfterFailures(failures: Int, holding: String): InMemoryEventLogFile =
    withContent(new InMemoryEventLogFile(opensThatFail = failures), holding)

  def neverOpening(holding: String): InMemoryEventLogFile = withContent(new InMemoryEventLogFile(opensThatFail = Int.MaxValue), holding)

  private def withContent(file: InMemoryEventLogFile, text: String): InMemoryEventLogFile = {
    file.append(text)
    file
  }
}
