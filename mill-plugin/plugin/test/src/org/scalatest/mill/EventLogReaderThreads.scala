package org.scalatest.mill

import org.scalatest.mill.eventlog.EventLogReader
import scala.jdk.CollectionConverters.*

private[mill] object EventLogReaderThreads {

  /** The live threads that read the event log file. */
  def countOf(eventLogFile: InMemoryEventLogFile): Int =
    Thread.getAllStackTraces.keySet.asScala.count(thread => thread.getName == EventLogReader.threadName(eventLogFile) && thread.isAlive)
}
