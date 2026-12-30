package org.scalatest.consolidation.testresults.state

import java.time.Instant
import org.scalatest.Assertions
import org.scalatest.consolidation.{ CapturedIO, ForkGroup, ModuleName, RunEvent, RunWithStartReports, Worker, WorkerIndex, WorkerResultEntry }
import org.scalatest.events.TestRunPart

private[consolidation] trait StateBuilders { this: Assertions =>

  val buildTool: BuildTool = BuildTool("Mill", "1.3.1")

  val core: ModuleName = ModuleName("core.test")

  val api: ModuleName = ModuleName("api.test")

  final class SettableClock(startingAt: Long) extends (() => Instant) {

    @volatile private var current = Instant.ofEpochMilli(startingAt)

    def apply(): Instant = current

    def setTo(millis: Long): Unit = current = Instant.ofEpochMilli(millis)
  }

  def clockAt(millis: Long): SettableClock = new SettableClock(millis)

  def started(clock: () => Instant = clockAt(0L)): ConsolidatedTestResultStateBuilder = ConsolidatedTestResultStateBuilder.start(buildTool, clock)

  def at(millis: Long): Option[Instant] = Some(Instant.ofEpochMilli(millis))

  def workerAt(forkGroup: Int, workerIndex: Int): Worker = Worker(ForkGroup.at(forkGroup), WorkerIndex(workerIndex))

  def stdout(text: String): CapturedIO = CapturedIO.Stdout(text)

  /**
   * The events of one run, written in event-log notation. A run's events are built together, so that each can name the
   * nodes of the run's structures.
   */
  def runEventsOf(notations: String*): Vector[RunEvent] =
    RunWithStartReports.build(TestRunPart.Events(notations.map(_.stripMargin).mkString("\n"))).events.map(built => RunEvent.of(built.event))

  def runOfCoreGiven(consolidation: ConsolidatedTestResultStateBuilder, notations: String*): RunResultStateBuilder = {
    val run = consolidation.module(core).addRun(None)
    runEventsOf(notations*).foreach(run.add)
    run
  }

  val resultWithoutEntries: Option[Vector[WorkerResultEntry]] = Some(Vector.empty)

  /** The state after a run whose test event log is lost: the log ends after the events given, and the worker's result has the entries given. */
  def stateOfRunWithLostLogGiven(notations: String*)(entries: WorkerResultEntry*): ConsolidatedTestResultState = {
    val consolidation = started()
    val run = runOfCoreGiven(consolidation, notations*)
    run.workerEnded(Some(entries.toVector))
    run.end()
    consolidation.state
  }

  extension (state: ConsolidatedTestResultState) {

    def moduleNamed(name: ModuleName): ModuleResultState =
      state.modules.find(_.name == name).getOrElse(fail(s"the state holds no module ${name.value}"))

    def coreTest: ModuleResultState = moduleNamed(core)

    def onlyRunOfCoreTest: RunResultState =
      coreTest.runs match {
        case Vector(run) => run
        case runs        => fail(s"expected one run of core.test, but it holds ${runs.size}")
      }

    def nodeNamed(name: String): ExecutionNode = {
      def withDescendants(node: ExecutionNode): Vector[ExecutionNode] = node +: node.children.flatMap(withDescendants)
      onlyRunOfCoreTest.suites.flatMap(withDescendants).find(_.name == name).getOrElse(fail(s"the run holds no suite, scope or test named $name"))
    }
  }

  val calculatorStructure: String =
    """|structure
       |  suite "CalculatorSuite", class "samples.CalculatorSuite"
       |    test "adds", label "- adds"
       |    test "pops", label "- pops"
       |    test "divides", label "- divides", ignored"""

  val runCompletes: String =
    """|run: RunCompleted
       |run ended completed"""
}
