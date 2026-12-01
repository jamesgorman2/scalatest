package org.scalatest.mill

import java.time.Instant
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.JsonWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class SameJsonOutputWithoutMillSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  private val module: ModuleName = ModuleName("core.test")

  private def jsonOutputReplaying(eventLog: String, json: JsonOutputRoot): String = {
    val moduleNode = json.moduleNode(module)
    // In the order the test command reads its clock: as the consolidation starts, as the module starts and ends, and
    // as the consolidation ends.
    val times = Iterator(json.startedAt, moduleNode.startedAt, moduleNode.endedAt, json.endedAt).map(Instant.ofEpochMilli)
    val consolidation = Consolidation.start(Vector(ModuleSelector("core.test", Vector(module))), json.buildTool, () => times.next())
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

  Feature("The same JSON output with and without Mill") {

    Scenario("Replaying the test command's run through the library writes the same JSON text") {
      Given("the test command was invoked as mill scalatest/test core.test -fJ <report>, for a module holding CalculatorSuite, whose test prints dividing now")
      val modules = new SampleJvmModules
      modules.add(module.value, Seq(SampleSuite.calculatorSuite))
      val outputFiles = new WorkspaceOutputFiles
      new TestCommandUnderTest(modules.build, outputFiles.targetAt, now = () => modules.now()).execute(module.value, "-fJ", outputFiles.pathOf(report).toString)
      val json = outputFiles.jsonRoot(report)

      When(
        "the run's test event log is fed directly to the library as the run of worker 0 of fork group 0, under module core.test, " +
          "with module selector core.test resolving to core.test and build tool Mill at the JSON output's version"
      )
      And("the text of each stdio item of the run node's output is fed as a line captured from that item's stream")
      And("the library's clock gives the root's and the module's start and end times as the JSON output gives them")
      val replayed = jsonOutputReplaying(modules.eventLogs.text(modules.eventLogs.written.head), json)

      Then("the JSON value the library writes is the JSON output, written as the same text")
      replayed shouldBe outputFiles.text(report)
    }
  }
}
