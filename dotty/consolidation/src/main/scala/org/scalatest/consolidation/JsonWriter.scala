package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.events.JsonWriter as JsonAppender

final class JsonWriter(
  writer: Writer,
  outputFilters: Set[OutputFilter] = Set.empty
) extends ConsolidatedWriter {

  def apply(consolidation: ConsolidatedTestResultState): Unit = {
    val appendable = new AppendableChunkedWriter(writer.print(flush = true))
    JsonAppender.write(JsonOutput.rootNode(consolidation, outputFilters), appendable)
    appendable.flush()
  }
}
