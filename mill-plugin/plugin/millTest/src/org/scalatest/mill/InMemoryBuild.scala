package org.scalatest.mill

import java.io.IOException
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
import scala.annotation.tailrec
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

/**
 * Runs the real `ScalatestCommand` on a build of several modules, without Mill's evaluator and without a forked JVM.
 *
 * Nothing runs by itself. The test runs or fails each task, and controls each test worker, in the order that it chooses.
 * Each step returns after all its effects have finished.
 */
private[mill] final class InMemoryBuild private (workspace: os.Path, terminal: Terminal, modules: Seq[InMemoryTestModule]) {

  val threads: InMemoryBuildThreads = new InMemoryBuildThreads

  val tickScheduler: SteppedTickScheduler = new SteppedTickScheduler

  private val console: MillsConsole = new MillsConsole(terminal)

  private val files: BreakableFiles = new BreakableFiles

  private val evaluator: InMemoryTaskEvaluator = new InMemoryTaskEvaluator(threads, workspace, nameOf)

  private var selectedModules: Vector[InMemorySelectedModule] = Vector.empty

  private var hasStarted: Boolean = false

  private var commandResult: Option[Either[ScalatestCommandException, Unit]] = None

  def startScalatestTest(arguments: String*): Unit = {
    val (consolidationArguments, testArguments) = parsed(arguments)
    startScalatestTest(consolidationArguments, testArguments)
  }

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
      log = console.log,
      charset = StandardCharsets.UTF_8,
      workspaceRoot = workspace,
      moduleTestOutputRoot = outputRoot,
      tickScheduler = tickScheduler,
      openFile = files.open
    )
    threads.start("in-memory scalatest/test") {
      val result = console.whileScalatestTestRuns(command.run(consolidationArguments, testArguments))
      threads.locked { commandResult = Some(result) }
    }
    threads.awaitIdle()
  }

  def selectedModule(name: ModuleName): InMemorySelectedModule =
    threads.locked(selectedModules).find(_.name == name).getOrElse(throw new IllegalArgumentException(s"scalatest/test is not running on ${ name.value }"))

  /** Moves the time forward. Each tick that falls due runs, and Mill then redraws its prompt once. */
  def advance(duration: FiniteDuration): Unit = {
    tickScheduler.advance(duration)
    console.advance(duration)
  }

  /** What `scalatest/test` has written to stdout until now. */
  def stdoutLines: Seq[String] = console.stdoutLines

  /** The lines of Mill's live prompt as Mill last drew it, with Mill's header first. */
  def promptLines: Seq[String] = console.promptLines

  /** The text of each prompt line that is neither Mill's header nor a task's line, without colour or the line's age. */
  def progressLines: Seq[String] =
    HumanReadableLines
      .withoutColourOrIndent(promptLines.drop(1))
      .filterNot(_.matches(InMemoryBuild.taskLine))
      .map(_.replaceFirst(InMemoryBuild.ageOfLine, ""))
      .filter(_.nonEmpty)

  /**
   * Moves only Mill's time. Mill shows a line that is added to its prompt, and hides one that is removed, 250 ms later. After
   * a second its header changes too, so Mill always redraws the prompt.
   */
  def showPromptChanges(): Unit = console.advance(1.second)

  /** Puts a file in the workspace, as an earlier evaluation of `scalatest/test` can leave one. */
  def addFile(file: os.SubPath, text: String): Unit = os.write(workspace / file, text)

  /** From now on, `scalatest/test` can neither create the file nor write to it. */
  def breakFile(file: os.SubPath, error: Throwable = new IOException("no space left")): Unit = files.breakWith(workspace / file, error)

  def linesOf(file: os.SubPath): Seq[String] = os.read.lines(workspace / file)

  def hasWritten(file: os.SubPath): Boolean = os.exists(workspace / file)

  def jsonRoot(file: os.SubPath): JsonOutputRoot = JsonOutputRoot.read(os.read(workspace / file))

  def run(task: Task[?]): Unit = evaluator.run(task)

  def fail(task: Task[?], error: String): Unit = evaluator.fail(task, error)

  def startFirstTestClass(module: ModuleName): InMemoryTestWorker = {
    val worker = launchTestWorkers(module).head
    startTestClassIn(worker)
    worker
  }

  def startTestClassInEachWorker(module: ModuleName): Unit = launchTestWorkers(module).foreach(startTestClassIn)

  def launchTestWorkers(module: ModuleName): Seq[InMemoryTestWorker] = {
    val selected = selectedModule(module)
    run(selected.testRun)
    selected.testWorkers
  }

  def failFirstTest(module: ModuleName): Unit = {
    val worker = startFirstTestClass(module)
    worker.fail(worker.startNextTest())
  }

  /** Do not call this after the checks, because it would run the modules' tests. */
  def runChecks(): Unit = evaluator.waitingTasks.foreach(evaluator.run)

  /** Runs everything that is left. Every test that runs succeeds. */
  @tailrec
  def finish(): CommandRun =
    threads.locked(commandResult) match {
      case Some(result) =>
        // Mill's prompt is live again for the next task of the command line.
        showPromptChanges()
        CommandRun(result.left.map(_.message), console.stdoutLines.mkString("\n"), console.stderrLines.mkString("\n"))
      case None =>
        val step = nextStep(_.runToEnd()).getOrElse(throw nothingLeftToRunError)
        step()
        finish()
    }

  /** Ends `scalatest/test`, so that its threads do not outlive the test. */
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

  private val taskLine: String = "[0-9]+(-[0-9]+)*\\].*"

  private val ageOfLine: String = "^([0-9]+[hms])+ ?"

  def within[A](modules: InMemoryTestModule*)(test: InMemoryBuild => A): A = withinTerminal(Terminal.withTickerOff)(modules*)(test)

  def withinTerminal[A](terminal: Terminal)(modules: InMemoryTestModule*)(test: InMemoryBuild => A): A =
    TemporaryFolder.within("in-memory-build-") { workspace =>
      val build = new InMemoryBuild(workspace, terminal, modules)
      // If closing the build threw a fatal error, `Using.resource` would throw that error instead of the test's failure.
      val result = resultOf(test(build))
      InMemoryBuildThreads.throwFirst(result.left.toSeq ++ build.close() ++ resultOf(build.console.close()).left.toSeq)
      result.fold(throw _, identity)
    }

  private def resultOf[A](body: => A): Either[Throwable, A] =
    try {
      Right(body)
    } catch {
      case thrown: Throwable => Left(thrown)
    }
}
