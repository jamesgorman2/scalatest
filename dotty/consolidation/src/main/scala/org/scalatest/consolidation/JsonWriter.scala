package org.scalatest.consolidation

import org.scalatest.consolidation.JsonOutput.toJsonValue
import org.scalatest.events.JsonWriter as JsonAppender

class JsonWriter (
  write: String => Unit
) extends ConsolidatedWriter {

  def apply(consolidatedRoot: ConsolidatedRoot): Unit = {
    val appendable = new AppendableChunkedWriter(write)
    JsonAppender.write(consolidatedRoot.toJsonValue, appendable)
    appendable.flush()
  }
}
