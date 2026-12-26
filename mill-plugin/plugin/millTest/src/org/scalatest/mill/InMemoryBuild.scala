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
 * A build of several modules in which the real `ScalatestCommand` runs without Mill's evaluator and without a forked JVM.
 * Nothing in it goes on by itself: a test runs or fails each task, and steps each test worker, in the order that it
 * chooses. Every step returns once all that follows from it is over.
 */
private[mill] final class InMemoryBuild private (workspace: os.Path, modules: Seq[InMemoryTestModule]) {

  val threads: SteppedThreads = new SteppedThreads

  private val console: MillsConsole = new MillsConsole

  private val evaluator: InMemoryTaskEvaluator = new InMemoryTaskEvaluator(threads, workspace, nameOf)

  private var selectedModules: Vector[InMemorySelectedModule] = Vector.empty

  private var hasStarted: Boolean = false

  private var outcome: Option[Either[ScalatestCommandException, Unit]] = None

  /** Start `scalatest/test` with the arguments that a user types after it. */
  def startScalatestTest(arguments: String*): Unit = {
    val (consolidationArguments, testArguments) = parsed(arguments)
    startScalatestTest(consolidationArguments, testArguments)
  }

  /** Start `scalatest/test`, halting on failure, with the other arguments that a user types after it. */
  def startScalatestTestHaltingOnFailure(arguments: String*): Unit = {
    val (consolidationArguments, testArguments) = parsed(arguments)
    startScalatestTest(consolidationArguments.copy(haltOnFailure = true), testArguments)
  }

  /** Start `scalatest/test`, which then waits for the test to run the check of each selected module. */
  def startScalatestTest(consolidationArguments: ConsolidationArguments, testArguments: Arguments.Parsed): Unit = {
    require(!hasStarted, "scalatest/test has already started")
    hasStarted = true
    val outputRoot = workspace / "out" / "test.dest"
    os.makeDir.all(outputRoot)
    val command = new ScalatestCommand(
      buildTool = BuildTool("Mill", "1.3.1"),
      moduleResolverFrom = settings => selectedModulesOf(_, settings),
      taskEvaluator = evaluator,
      now = () => Instant.EPOCH,
      outputCapture = new OutputCapture(console.log, StandardCharsets.UTF_8),
      workspaceRoot = workspace,
      moduleTestOutputRoot = outputRoot
    )
    threads.start("in-memory scalatest/test") {
      val ended = command.run(consolidationArguments, testArguments)
      threads.locked { outcome = Some(ended) }
    }
    threads.awaitRest()
  }

  /** A module that `scalatest/test` is running on. */
  def selectedModule(name: ModuleName): InMemorySelectedModule =
    threads.locked(selectedModules).find(_.name == name).getOrElse(throw new IllegalArgumentException(s"scalatest/test is not running on ${ name.value }"))

  def hasWritten(file: os.SubPath): Boolean = os.exists(workspace / file)

  /** The root of the JSON output that `scalatest/test` has written to the file of an `-fJ`. */
  def jsonRoot(file: os.SubPath): JsonOutputRoot = JsonOutputRoot.read(os.read(workspace / file))

  /** Run a task that is held, until it ends or waits for a test worker. */
  def run(task: Task[?]): Unit = evaluator.run(task)

  /** Fail a task that has not run, such as the compile of a module whose tests are held. */
  def fail(task: Task[?], error: String): Unit = evaluator.fail(task, error)

  /**
   * Run the task of a module's tests, which is held, then start the module's first test worker and that worker's first
   * test class. Give the worker.
   */
  def startFirstTestClass(module: ModuleName): InMemoryTestWorker = {
    val worker = launchTestWorkers(module).head
    startTestClassIn(worker)
    worker
  }

  /** Run the task of a module's tests, which is held, then start each of the module's test workers and a test class in it. */
  def startTestClassInEachWorker(module: ModuleName): Unit = launchTestWorkers(module).foreach(startTestClassIn)

  /** Run the task of a module's tests, which is held. Give the test workers that it launches, none of which has started. */
  def launchTestWorkers(module: ModuleName): Seq[InMemoryTestWorker] = {
    val selected = selectedModule(module)
    run(selected.testRun)
    selected.testWorkers
  }

  def failFirstTest(module: ModuleName): Unit = {
    val worker = startFirstTestClass(module)
    worker.fail(worker.startNextTest())
  }

  /**
   * Run each check that is held, in the order in which `scalatest/test` gives them. Do not call it once every check has
   * run: the tasks held then are the modules' tests, and it would run them.
   */
  def runChecks(): Unit = evaluator.heldTasks.foreach(evaluator.run)

  /**
   * Let everything that is left run: first each held task, then each test worker. Every test that has not ended succeeds.
   */
  @tailrec
  def finish(): CommandRun =
    threads.locked(outcome) match {
      case Some(ended) =>
        CommandRun(ended.left.map(_.message), console.stdoutLines.mkString("\n"), console.stderrLines.mkString("\n"))
      case None =>
        val step = nextStep(_.runToEnd()).getOrElse(throw nothingLeftToRun)
        step()
        finish()
    }

  /**
   * End `scalatest/test`, so that none of its threads outlives the test. Go on after an error until nothing is left. Give
   * each error, in order.
   */
  @tailrec
  private def close(errors: Vector[Throwable] = Vector.empty): Seq[Throwable] =
    // Each step takes its task or its worker from what is left even where it throws, so this always ends.
    nextStep(_.exitNow()) match {
      case Some(step) => close(errors ++ InMemoryBuild.resultOf(step()).left.toOption)
      case None => errors ++ Option.unless(threads.haveEnded)(nothingLeftToRun)
    }

  private def startTestClassIn(worker: InMemoryTestWorker): Unit = {
    worker.start()
    worker.startNextTestClass()
  }

  private def parsed(arguments: Seq[String]): (ConsolidationArguments, Arguments.Parsed) =
    PluginArgumentParser.default.parse(arguments).fold(throw _, identity)

  private def nextStep(endWorker: InMemoryTestWorker => Unit): Option[() => Unit] =
    evaluator.heldTasks.headOption
      .map(task => () => evaluator.run(task))
      .orElse(testWorkersLeft.headOption.map(worker => () => endWorker(worker)))

  private def testWorkersLeft: Seq[InMemoryTestWorker] = threads.locked(selectedModules).flatMap(_.testWorkers).filterNot(_.hasExited)

  private def nothingLeftToRun: IllegalStateException =
    new IllegalStateException("scalatest/test has not ended, and no task or test worker is left to run")

  private def selectedModulesOf(selector: ModuleSelectorArgument, settings: SelectedModule.Settings): Either[ModuleSelectorFailure, Seq[SelectedModule]] = {
    val selected = modules.filter(_.name.value == selector.toString).map(new InMemorySelectedModule(_, settings, threads))
    threads.locked { selectedModules ++= selected }
    Either.cond(selected.nonEmpty, selected, ModuleSelectorFailure.NoTestModule(selector))
  }

  private def nameOf(task: Task[?]): Option[TaskName] =
    threads.locked(selectedModules).find(_.compile == task).map(module => TaskName(s"${ module.name.value }.compile"))
}

private[mill] object InMemoryBuild {

  /**
   * Run `test` on a new build, then close the build and delete its files. Throw the test's own failure or, where it has
   * none, the first error of closing the build, with each later error as suppressed.
   */
  def within[A](modules: InMemoryTestModule*)(test: InMemoryBuild => A): A =
    TemporaryFolder.within("in-memory-build-") { workspace =>
      val build = new InMemoryBuild(workspace, modules)
      // `Using.resource` would throw a fatal error of closing the build in place of the test's own failure.
      val result = resultOf(test(build))
      SteppedThreads.throwFirst(result.left.toSeq ++ build.close())
      result.fold(throw _, identity)
    }

  private def resultOf[A](body: => A): Either[Throwable, A] =
    try {
      Right(body)
    } catch {
      case thrown: Throwable => Left(thrown)
    }
}
