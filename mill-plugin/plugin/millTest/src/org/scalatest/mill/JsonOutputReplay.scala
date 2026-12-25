package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex

/**
 * Feeds a module's one run to the library without Mill and gives the JSON text the library writes. The run is fed as
 * worker 0 of fork group 0, from its event log and the stdio items of its run node in `json`. The clock gives the times
 * `json` holds.
 */
private[mill] object JsonOutputReplay {

  def of(module: ModuleName, eventLog: String, json: JsonOutputRoot): String = {
    val moduleNode = json.moduleNode(module)
    // In the order `scalatest/test` reads its clock: as the consolidation starts, as the module starts and ends, and
    // as the consolidation ends.
    val times = Iterator(json.startedAt, moduleNode.startedAt, moduleNode.endedAt, json.endedAt).map(Instant.ofEpochMilli)
    val consolidation = SelectedModulesConsolidation.start(SelectedModulesConsolidation.moduleSelectorsOf(Seq(module)), json.buildTool, () => times.next())
    val builder = consolidation.module(module)
    builder.start()
    val run = builder.addRun(Some(Worker(ForkGroup.at(0), WorkerIndex(0))))
    eventLog.linesIterator.foreach(line => run.add(RunEvent.decode(line)))
    moduleNode.runs.head.capturedLines.foreach(line => run.add(line))
    run.end()
    builder.end()
    consolidation.end()
    val written = new RecordingWriter
    JsonWriter(written)(consolidation.state)
    written.text
  }
}
