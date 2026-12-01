package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex

/**
 * The JSON output the library writes, without Mill, from a module's one run, which the test command ran as worker 0 of
 * fork group 0 and wrote as `json`: its event log, the stdio items of its run node, and the times `json` gives.
 */
private[mill] object JsonOutputReplay {

  def of(module: ModuleName, eventLog: String, json: JsonOutputRoot): String = {
    val moduleNode = json.moduleNode(module)
    // In the order the test command reads its clock: as the consolidation starts, as the module starts and ends, and
    // as the consolidation ends.
    val times = Iterator(json.startedAt, moduleNode.startedAt, moduleNode.endedAt, json.endedAt).map(Instant.ofEpochMilli)
    val consolidation = Consolidation.start(Vector(ModuleSelector(module.value, Vector(module))), json.buildTool, () => times.next())
    consolidation.startModule(module)
    consolidation.addRun(module, Some(Worker(ForkGroup.at(0), WorkerIndex(0)))) { feed =>
      eventLog.linesIterator.foreach(line => feed.add(RunEvent.decode(line)))
      moduleNode.runs.head.capturedLines.foreach(line => feed.add(line))
    }
    consolidation.endModule(module)
    consolidation.end()
    val text = new StringBuilder
    consolidation.write(Vector(JsonWriter(piece => text.append(piece))))
    text.toString
  }
}
