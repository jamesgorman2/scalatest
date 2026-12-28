package org.scalatest.mill

import java.nio.charset.StandardCharsets
import org.scalatest.arguments.Arguments
import org.scalatest.arguments.WildcardArgument
import org.scalatest.concurrent.Signaler
import org.scalatest.concurrent.ThreadSignaler
import org.scalatest.concurrent.TimeLimits.failAfter
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.consolidation.Worker
import org.scalatest.consolidation.WorkerIndex
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.ModuleResultState
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.consolidation.testresults.state.RunResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.mill.InMemoryJvmTestModule.Launch
import org.scalatest.mill.arguments.RunArguments
import org.scalatest.mill.eventlog.EventLogReader
import org.scalatest.mill.output.RunnerOutputCapture
import org.scalatest.mill.workers.ForkGroupLabel
import org.scalatest.mill.workers.ForkGroupWork
import org.scalatest.mill.workers.HaltOnFirstFailure
import org.scalatest.mill.workers.JvmTestModuleRunner
import org.scalatest.mill.workers.WorkPlan
import org.scalatest.mill.workers.WorkPlanFailure
import org.scalatest.mill.workers.WorkPlanner
import org.scalatest.mill.workers.WorkerExit
import org.scalatest.mill.workers.WorkerLauncher
import org.scalatest.mill.workers.WorkerProvider
import scala.collection.mutable
import scala.concurrent.Future
import scala.concurrent.duration.DurationInt

/**
 * The module `core.test`, run by a `JvmTestModuleRunner` over a work plan, workers and event logs in memory.
 *
 * @param workPlan           the module's work plan, or the reason that it does not have one. Evaluated when the runner plans
 *                           the work.
 * @param launchesOf         returns the launch of each worker of a fork group. If it throws, the runner fails to write the
 *                           fork group's files.
 * @param runArguments       the ScalaTest arguments of the module's runs
 * @param workerCaptured     if true, each worker runs inside the capture of its output
 * @param beforeWait         called each time, before the runner waits for a worker to exit
 * @param haltOnFirstFailure halts `scalatest/test` if the module fails. Evaluated when the module runs.
 * @param afterEventAdded    called on the thread of the event log reader, after an event is added to its run and before the
 *                           runner checks for a failure
 */
private[mill] final class InMemoryJvmTestModule(
    workPlan: => Either[WorkPlanFailure, WorkPlan],
    launchesOf: ForkGroupWork => Seq[Launch],
    runArguments: RunArguments = InMemoryJvmTestModule.unfiltered,
    workerCaptured: Boolean = true,
    beforeWait: () => Unit = () => (),
    haltOnFirstFailure: => HaltOnFirstFailure = SampleHaltOnFirstFailure.disabled,
    afterEventAdded: RunEvent => Unit = _ => ()
) {

  private val name: ModuleName = ModuleName("core.test")

  private val consolidation: ConsolidatedTestResultStateBuilder = SelectedModulesConsolidation.start(Seq(name))

  val folder: os.Path = os.pwd / "out" / "modules" / name.value

  private val eventLogs = mutable.LinkedHashMap.empty[os.Path, InMemoryEventLogFile]

  private var eventLogReaders: Vector[EventLogReader] = Vector.empty

  /** The event log file given to each worker, in the order the workers were launched. */
  def eventLogFiles: Seq[os.Path] = eventLogs.keys.toSeq

  def consolidatedTestResultState: ConsolidatedTestResultState = consolidation.state

  def state: ModuleResultState = consolidatedTestResultState.modules.find(_.name == name).getOrElse(throw new IllegalStateException(s"${name.value} has not run"))

  def failures: Seq[String] = state.attachments.failures

  def awaitEventLogReaders(): Unit = eventLogReaders.foreach(_.awaitEnd())

  /** Run the module's tests, then end the consolidation. */
  def run(): Unit = {
    val runner = new JvmTestModuleRunner(
      name,
      consolidation,
      InMemoryWorkPlanner,
      _ => LaunchedWorkerProvider,
      runArguments,
      StandardCharsets.UTF_8,
      newEventLogReader,
      awaitNextExit => {
        beforeWait()
        awaitNextExit()
      },
      haltOnFirstFailure
    )
    given signaler: Signaler = ThreadSignaler
    failAfter(5.seconds)(runner.run())
    consolidation.end()
  }

  private def newEventLogReader(path: os.Path, addRun: () => RunResultStateBuilder, addEvent: (RunResultStateBuilder, RunEvent) => Unit): EventLogReader = {
    val reader = new EventLogReader(
      eventLogs.getOrElseUpdate(path, InMemoryEventLogFile()),
      addRun,
      (run, event) => addEvent(new RunWithEventCallback(run), event),
      hasExited = _ => true,
      pollInterval = 1.millis
    )
    eventLogReaders :+= reader
    reader
  }

  private final class RunWithEventCallback(run: RunResultStateBuilder) extends RunResultStateBuilder {

    export run.{add as _, *}

    def add(event: RunEvent): Unit = {
      run.add(event)
      afterEventAdded(event)
    }

    def add(line: CapturedIO): Unit = run.add(line)
  }

  private object InMemoryWorkPlanner extends WorkPlanner {
    def plan(module: ModuleResultStateBuilder): Either[WorkPlanFailure, WorkPlan] = workPlan
  }

  private object LaunchedWorkerProvider extends WorkerProvider {
    def workersFor(work: ForkGroupWork): Seq[WorkerLauncher] =
      launchesOf(work).zipWithIndex.map((launch, index) => new InMemoryWorkerLauncher(work, index, launch))
  }

  private final class InMemoryWorkerLauncher(work: ForkGroupWork, index: Int, launch: Launch) extends WorkerLauncher {

    val worker: Worker = Worker(work.forkGroup, WorkerIndex(index))

    val directory: os.Path = folder / work.outputDirectory / s"worker-$index"

    @volatile private var hasStarted: Boolean = false

    def launch(eventLogFile: os.Path, output: RunnerOutputCapture, requestStart: () => Boolean): Future[WorkerExit] = {
      hasStarted = !workerCaptured || requestStart()
      if (hasStarted) launch(eventLogs(eventLogFile)) else Future.successful(WorkerExit.NotStarted)
    }

    def testClassesTaken: Set[TestClassName] = if (hasStarted) work.testClasses.toSet else Set.empty
  }
}

private[mill] object InMemoryJvmTestModule {

  /** What a worker does once its process starts, given its event log. */
  type Launch = InMemoryEventLogFile => Future[WorkerExit]

  object Launch {

    def writing(eventLog: String, exit: WorkerExit): Launch = { file =>
      file.append(eventLog)
      Future.successful(exit)
    }

    def exiting(exit: WorkerExit): Launch = _ => Future.successful(exit)
  }

  private val samplesOnly: Arguments.Parsed = Arguments.Parsed(wildcardArgument = Some(WildcardArgument.from("samples")))

  val unfiltered: RunArguments = RunArguments.from(Arguments.Parsed(), Arguments.Parsed())

  /** The run arguments under `scalatest/test -- -w samples`. */
  val filteredByCommand: RunArguments = RunArguments.from(Arguments.Parsed(), samplesOnly)

  /** The run arguments of a module whose `testArgsDefault` is `-w samples`. */
  val filteredByModule: RunArguments = RunArguments.from(samplesOnly, Arguments.Parsed())

  /** A module that has one fork group for each launch, whose one worker does it. */
  def withWorkerPerForkGroup(launches: Launch*): InMemoryJvmTestModule =
    new InMemoryJvmTestModule(planOf(launches.size), work => Seq(launches(work.forkGroup.position)))

  /** The work of the fork group at `position` of a module's two, in the folder `group-<position>`, without a class. */
  def forkGroupAt(position: Int): ForkGroupWork = ForkGroupWork(ForkGroup.at(position), ForkGroupLabel.of(position, 2), os.sub / s"group-$position", Nil)

  def planOf(forkGroups: Int): Either[WorkPlanFailure, WorkPlan] = Right(WorkPlan((0 until forkGroups).map(forkGroupAt(_))))
}
