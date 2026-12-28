package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.time.Instant
import mill.api.Task
import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.BuildTool
import org.scalatest.mill.arguments.ConsolidationArguments
import org.scalatest.mill.arguments.ModuleSelectorArgument
import org.scalatest.mill.arguments.PluginArgumentParser
import org.scalatest.mill.command.ScalatestCommand
import org.scalatest.mill.evaluation.TaskName
import org.scalatest.mill.modules.ModuleSelectorFailure
import org.scalatest.mill.modules.SelectedModule
import org.scalatest.mill.output.OutputCapture
import scala.annotation.tailrec

/**
 * Runs the real `ScalatestCommand` on a build of several modules, without Mill's evaluator and without a forked JVM.
 *
 * Nothing runs by itself. The test runs or fails each task, and controls each test worker, in the order that it chooses.
 * Each step returns after all its effects have finished.
 */
private[mill] final class InMemoryBuild private (workspace: os.Path, modules: Seq[InMemoryTestModule]) {

  val threads: InMemoryBuildThreads = new InMemoryBuildThreads

  private val console: MillsConsole = new MillsConsole

  private val evaluator: InMemoryTaskEvaluator = new InMemoryTaskEvaluator(threads, workspace, nameOf)

  private var selectedModules: Vector[InMemorySelectedModule] = Vector.empty

  private var hasStarted: Boolean = false

  private var commandResult: Option[Either[ScalatestCommandException, Unit]] = None

  def startScalatestTest(arguments: String*): Unit = {
    val (consolidationArguments, testArguments) = parsed(arguments)
    startScalatestTest(consolidationArguments, testArguments)
  }

  /** Starts `scalatest/test`, which then waits for the test to run the check of each selected module. */
  def startScalatestTest(consolidationArguments: ConsolidationArguments, testArguments: Arguments.Parsed): Unit = {
    require(!hasStarted, "scalatest/test has already started")
    hasStarted = true
    val outputRoot = workspace / "out" / "test.dest"
    os.makeDir.all(outputRoot)
    val command = new ScalatestCommand(
      buildTool = BuildTool("Mill", "1.3.1"),
      createModuleResolver = settings => selectModules(_, settings),
      taskEvaluator = evaluator,
      now = () => Instant.EPOCH,
      outputCapture = new OutputCapture(console.log, StandardCharsets.UTF_8),
      workspaceRoot = workspace,
      moduleTestOutputRoot = outputRoot
    )
    threads.start("in-memory scalatest/test") {
      val result = command.run(consolidationArguments, testArguments)
      threads.locked { commandResult = Some(result) }
    }
    threads.awaitIdle()
  }

  def selectedModule(name: ModuleName): InMemorySelectedModule =
    threads.locked(selectedModules).find(_.name == name).getOrElse(throw new IllegalArgumentException(s"scalatest/test is not running on ${ name.value }"))

  def hasWritten(file: os.SubPath): Boolean = os.exists(workspace / file)

  /** Reads the JSON output that `scalatest/test` wrote to the file. */
  def jsonRoot(file: os.SubPath): JsonOutputRoot = JsonOutputRoot.read(os.read(workspace / file))

  /** Runs a waiting task until it ends or waits for a test worker. */
  def run(task: Task[?]): Unit = evaluator.run(task)

  /** Fails a task that has not run, such as the compile of a module whose tests have not started. */
  def fail(task: Task[?], error: String): Unit = evaluator.fail(task, error)

  /** Starts the module's tests, its first test worker and that worker's first test class. Returns the worker. */
  def startFirstTestClass(module: ModuleName): InMemoryTestWorker = {
    val worker = launchTestWorkers(module).head
    startTestClassIn(worker)
    worker
  }

  /** Starts the module's tests, then each of its test workers and one test class in each worker. */
  def startTestClassInEachWorker(module: ModuleName): Unit = launchTestWorkers(module).foreach(startTestClassIn)

  /** Starts the module's tests. Returns the test workers that this launches. They do not start until the test starts them. */
  def launchTestWorkers(module: ModuleName): Seq[InMemoryTestWorker] = {
    val selected = selectedModule(module)
    run(selected.testRun)
    selected.testWorkers
  }

  def failFirstTest(module: ModuleName): Unit = {
    val worker = startFirstTestClass(module)
    worker.fail(worker.startNextTest())
  }

  /** Runs the check of each selected module. Do not call this after the checks, because it would run the modules' tests. */
  def runChecks(): Unit = evaluator.waitingTasks.foreach(evaluator.run)

  /** Runs everything that is left: each waiting task, then each test worker. Every test that runs succeeds. */
  @tailrec
  def finish(): CommandRun =
    threads.locked(commandResult) match {
      case Some(result) =>
        CommandRun(result.left.map(_.message), console.stdoutLines.mkString("\n"), console.stderrLines.mkString("\n"))
      case None =>
        val step = nextStep(_.runToEnd()).getOrElse(throw nothingLeftToRunError)
        step()
        finish()
    }

  /**
   * Ends `scalatest/test`, so that its threads do not outlive the test. It continues after an error. Returns the errors, in
   * order.
   */
  @tailrec
  private def close(errors: Vector[Throwable] = Vector.empty): Seq[Throwable] =
    // Each step removes a task or a worker from those that are left, even if the step throws, so this always ends.
    nextStep(_.exitNow()) match {
      case Some(step) => close(errors ++ InMemoryBuild.resultOf(step()).left.toOption)
      case None => errors ++ Option.unless(threads.haveEnded)(nothingLeftToRunError)
    }

  private def startTestClassIn(worker: InMemoryTestWorker): Unit = {
    worker.start()
    worker.startNextTestClass()
  }

  private def parsed(arguments: Seq[String]): (ConsolidationArguments, Arguments.Parsed) =
    PluginArgumentParser.default.parse(arguments).fold(throw _, identity)

  private def nextStep(endWorker: InMemoryTestWorker => Unit): Option[() => Unit] =
    evaluator.waitingTasks.headOption
      .map(task => () => evaluator.run(task))
      .orElse(remainingTestWorkers.headOption.map(worker => () => endWorker(worker)))

  private def remainingTestWorkers: Seq[InMemoryTestWorker] = threads.locked(selectedModules).flatMap(_.testWorkers).filterNot(_.hasExited)

  private def nothingLeftToRunError: IllegalStateException =
    new IllegalStateException("scalatest/test has not ended, and no task or test worker is left to run")

  private def selectModules(selector: ModuleSelectorArgument, settings: SelectedModule.Settings): Either[ModuleSelectorFailure, Seq[SelectedModule]] = {
    val selected = modules.filter(_.name.value == selector.toString).map(new InMemorySelectedModule(_, settings, threads))
    threads.locked { selectedModules ++= selected }
    Either.cond(selected.nonEmpty, selected, ModuleSelectorFailure.NoTestModule(selector))
  }

  private def nameOf(task: Task[?]): Option[TaskName] =
    threads.locked(selectedModules).find(_.compile == task).map(module => TaskName(s"${ module.name.value }.compile"))
}

private[mill] object InMemoryBuild {

  /**
   * Runs `test` on a new build, then closes the build and deletes its files. If the test fails, throws the test's failure.
   * Otherwise, throws the first error from closing the build. Later errors are suppressed exceptions of the one thrown.
   */
  def within[A](modules: InMemoryTestModule*)(test: InMemoryBuild => A): A =
    TemporaryFolder.within("in-memory-build-") { workspace =>
      val build = new InMemoryBuild(workspace, modules)
      // If closing the build threw a fatal error, `Using.resource` would throw that error instead of the test's failure.
      val result = resultOf(test(build))
      InMemoryBuildThreads.throwFirst(result.left.toSeq ++ build.close())
      result.fold(throw _, identity)
    }

  private def resultOf[A](body: => A): Either[Throwable, A] =
    try {
      Right(body)
    } catch {
      case thrown: Throwable => Left(thrown)
    }
}
