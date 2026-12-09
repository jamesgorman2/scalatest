package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.EndedConsolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.ScalaTestArgument
import scala.util.control.NonFatal

/**
 * @param capture the capture of the output of the tasks that `scalatest/test` runs, whose phase this run drives
 * @param withPartialLinesPassed passes on the partial lines of the streams of `scalatest/test` itself, then runs the
 *                               action it is given, as `TestCommandStream.withPartialLinesPassed` does. Do not
 *                               call it while holding a lock: each stream's lock comes before the capture's.
 * @param workspaceRoot the folder a relative output file path resolves against
 * @param clearedModuleFolder removes a module's folder with all it holds, creates it again, empty, and gives its path
 */
private[mill] final class TestCommandRun[M](
    build: TestCommandBuild[M],
    capture: TaskOutputCapture,
    withPartialLinesPassed: [A] => (() => A) => A,
    workspaceRoot: Path,
    outputTargetAt: (Path, OutputLetter) => ConsolidatedOutputTarget,
    clearedModuleFolder: ModuleName => Path,
    stdout: String => Unit,
    buildTool: BuildTool,
    lineSeparator: String,
    now: () => Instant
) {

  def execute(arguments: Seq[String]): Either[TestCommandFailure, Unit] = {
    val capturedConsolidation = new TestCommandRun.CapturedConsolidation(capture, withPartialLinesPassed)
    try {
      for {
        commandArguments <- TestCommandArguments.parse(arguments, workspaceRoot)
        outputFiles = new ConsolidatedOutputFiles(commandArguments.outputFiles, outputTargetAt, lineSeparator, write => build.allowingWritesAnywhere(write))
        _ <- build.allowingWritesAnywhere(outputFiles.delete())
        selection <- build.select(commandArguments.moduleSelectors)
        _ <- checkAndRunTests(commandArguments, outputFiles, selection, capturedConsolidation)
      } yield ()
    } finally {
      capturedConsolidation.executionEnded()
    }
  }

  private def checkAndRunTests(
      commandArguments: TestCommandArguments,
      outputFiles: ConsolidatedOutputFiles,
      selection: SelectedModules[M],
      capturedConsolidation: TestCommandRun.CapturedConsolidation
  ): Either[TestCommandFailure, Unit] = {
    val (jvmModules, otherModules) = selection.all.partition(_.isJvm)
    val checkResults = build.check(jvmModules)
    // A module whose check failed is not a module that `scalatest/test` cannot run: its failure alone does not stop the
    // other modules' tests.
    val (failedChecks, checkedModules) = jvmModules.partitionMap(module => TestCommandRun.CheckedModule.from(module, checkResults(module)))
    val (jvmModuleReasons, modulesWithRunArguments) = checkedModules.partitionMap(_.withRunArguments(commandArguments.frameworkArguments))
    val cannotRunReasons = otherModules.map(module => CannotRunReason.NotJvm(module.name)) ++ jvmModuleReasons.flatten
    if (cannotRunReasons.nonEmpty)
      Left(TestCommandFailure.CannotRunModules(cannotRunReasons.sortBy(_.module.value), failedChecks.sortBy(_.module.value)))
    else
      runTests(commandArguments, outputFiles, selection, modulesWithRunArguments, failedChecks, capturedConsolidation)
  }

  private def runTests(
      commandArguments: TestCommandArguments,
      outputFiles: ConsolidatedOutputFiles,
      selection: SelectedModules[M],
      modulesWithRunArguments: Seq[TestCommandRun.ModuleWithRunArguments[M]],
      failedChecks: Seq[FailedModuleCheck],
      capturedConsolidation: TestCommandRun.CapturedConsolidation
  ): Either[TestCommandFailure, Unit] = {
    val moduleFolders = build.allowingWritesAnywhere(selection.all.map(module => module.name -> clearedModuleFolder(module.name)).toMap)
    val stdoutCharacters = commandArguments.stdoutCharacters
    val stdoutWriter = Option.when(stdoutCharacters.writesHumanReadableOutput)(stdoutCharacters.humanReadableWriter(stdout))
    val consolidation = capturedConsolidation.start(selection.moduleSelectors, buildTool, now)
    val selectedModulesRun =
      new TestCommandRun.SelectedModulesRun(consolidation, modulesWithRunArguments.map(module => module.runnableIn(moduleFolders(module.name))))
    selectedModulesRun.attachCheckFailures(failedChecks)
    val runFailures = selectedModulesRun.runTests(build, commandArguments.classGlobs)
    selectedModulesRun.attachStillRunningFailures(runReturned = runFailures.isDefined)
    selectedModulesRun.awaitStartedModuleRuns()
    selectedModulesRun.attachModuleRunFailures(runFailures)
    val ended = capturedConsolidation.end(consolidation)
    // The files come first: a file's writer records its own failure and lets the next writer run, but an exception
    // from the stdout writer stops every writer after it. Mill's console writes never throw, so such an exception is a
    // defect and escapes uncaught.
    ended.write(outputFiles.writers ++ stdoutWriter.toVector)
    outputFiles.writeFailure.toLeft(()).flatMap { _ =>
      if (ended.state.failed)
        Left(TestCommandFailure.NodesFailed(selectedModulesRun.rootFailed, consolidation.modulesThatHaveFailed))
      else
        Right(())
    }
  }
}

private[mill] object TestCommandRun {

  /**
   * For one execution, starts and ends the consolidation, and tells the capture when it does.
   *
   * The capture is told under the locks of the evaluation's own streams, just after their partial lines are passed
   * on. The part of a line written before the start therefore reaches the console, and the part written before the end
   * is captured. Other writes of those streams do not reach the capture between the partial lines and the phase change.
   *
   * Where the execution returns or throws before the consolidation starts, the capture sends the writes it holds to the
   * console. Where it throws after the consolidation starts and before it ends, the capture sends every later write to
   * the console. The consolidation is then left open and never written, because ending it could throw in place of what
   * the execution threw.
   */
  private final class CapturedConsolidation(capture: TaskOutputCapture, withPartialLinesPassed: [A] => (() => A) => A) {

    private var phase: ConsolidationPhase = ConsolidationPhase.NotStarted

    def start(moduleSelectors: Seq[ModuleSelector], buildTool: BuildTool, now: () => Instant): Consolidation = {
      val consolidation = Consolidation.start(moduleSelectors, buildTool, now)
      withPartialLinesPassed(() => capture.consolidationStarted(consolidation))
      phase = ConsolidationPhase.Started
      consolidation
    }

    def end(consolidation: Consolidation): EndedConsolidation = {
      phase = ConsolidationPhase.Ended
      withPartialLinesPassed(() => capture.endConsolidation(consolidation.end()))
    }

    def executionEnded(): Unit =
      phase match {
        case ConsolidationPhase.NotStarted => capture.testCommandStoppedBeforeTheConsolidationStarted()
        case ConsolidationPhase.Started => capture.testCommandStoppedWithTheConsolidationOpen()
        case ConsolidationPhase.Ended => ()
      }
  }

  private enum ConsolidationPhase {
    case NotStarted
    case Started
    case Ended
  }

  // Every root failure reaches the root through `attachRootFailure`, so `rootFailed` knows whether the root has a
  // failure attached.
  private final class SelectedModulesRun[M](consolidation: Consolidation, modules: Seq[RunnableModule[M]]) {

    private val gate = new ModuleRunGate
    private val moduleRuns = modules.map(module => new ModuleRun(module, gate))
    private var rootFailureAttached = false

    def rootFailed: Boolean = rootFailureAttached

    def attachCheckFailures(failedChecks: Seq[FailedModuleCheck]): Unit =
      failedChecks.foreach(failedCheck => attachModuleFailure(failedCheck.module, Some(failedCheck.message)))

    /** @return what the build's run gave, or `None` where it threw or was not called */
    def runTests(build: TestCommandBuild[M], classGlobs: Seq[ClassGlob]): Option[ModuleRun[M] => Option[String]] =
      // After a root failure the gate refuses every module run, so the build's run would only evaluate the inputs of
      // modules whose tests cannot start.
      if (rootFailureAttached)
        None
      else
        catchingRootFailure {
          // Mill's executor can start a module's task after its evaluation has returned or thrown. The gate, closed
          // either way, refuses that task's module run.
          try {
            build.run(moduleRuns, classGlobs, consolidation)
          } finally {
            gate.close()
          }
        }.toOption

    // Mill's evaluation returns only once every task it runs has ended, so a module run still running after the build's
    // run returned is one whose task the evaluation did not wait for. Where the run threw, Mill may still be running
    // tasks, and the wait lets their module runs end.
    def attachStillRunningFailures(runReturned: Boolean): Unit =
      if (runReturned)
        moduleRuns.filter(_.isRunning).foreach(moduleRun => attachRootFailure(stillRunningFailure(moduleRun.module.name)))

    // A module run's failure is known only once the run has ended, so every failure is read after this wait.
    def awaitStartedModuleRuns(): Unit = gate.awaitEnd(moduleRuns)

    // A module's tests do not attach a failure where they throw or where the build skips them after an upstream
    // failure, so the evaluation attaches it here.
    def attachModuleRunFailures(runFailures: Option[ModuleRun[M] => Option[String]]): Unit = {
      // Every failure is read before any is attached, so a root failure while reading one module's failure gives
      // `testsDidNotRunFailure` to every module whose tests never started and that does not have a failure of its own,
      // whatever order the modules are read in.
      val failuresRead = moduleRuns.map(moduleRun => readFailure(moduleRun, runFailures))
      val rootFailedBeforeAttaching = rootFailureAttached
      failuresRead.foreach(failureRead => attachModuleFailure(failureRead.moduleName, failureRead.failureToAttach(rootFailedBeforeAttaching)))
    }

    private def readFailure(moduleRun: ModuleRun[M], runFailures: Option[ModuleRun[M] => Option[String]]): ModuleFailureRead[M] =
      ModuleFailureRead(moduleRun, catchingRootFailure(failureOf(moduleRun, runFailures)))

    // Each module's failure is attached in a catch of its own, so that a root failure while attaching one module's
    // failure does not stop the others being attached.
    private def attachModuleFailure(moduleName: ModuleName, failure: Option[String]): Unit =
      catchingRootFailure(failure.foreach(message => consolidation.addModuleFailure(moduleName, message)))

    private def catchingRootFailure[A](step: => A): Either[RootFailureAttached.type, A] =
      try {
        Right(step)
      } catch {
        case NonFatal(thrown) =>
          attachRootFailure(ThrownException.errorOf(thrown))
          Left(RootFailureAttached)
      }

    // The gate closes before the root's failure is attached, so a module run entered once the root has a failure is
    // always refused.
    private def attachRootFailure(failure: String): Unit = {
      gate.close()
      consolidation.addRootFailure(failure)
      rootFailureAttached = true
    }
  }

  /**
   * Called only after the evaluation has waited for every module run that the gate started to end.
   *
   * @param runFailures what the build's run gave, or `None` where it threw or was not called
   */
  private def failureOf[M](moduleRun: ModuleRun[M], runFailures: Option[ModuleRun[M] => Option[String]]): Option[String] =
    moduleRun.state match {
      case ModuleRun.State.NotEntered => runFailures.flatMap(failureOfModuleRun => failureOfModuleRun(moduleRun))
      case ModuleRun.State.Ended(thrown) => thrown.map(ThrownException.errorOf)
      case ModuleRun.State.Running =>
        throw new IllegalStateException(s"the tests of ${moduleRun.module.name.value} were still running after scalatest/test waited for them to end")
    }

  val testsDidNotRunFailure: String = "the tests did not run, because of a failure attached to the root"

  private final case class ModuleFailureRead[M](moduleRun: ModuleRun[M], ownFailureRead: Either[RootFailureAttached.type, Option[String]]) {

    def moduleName: ModuleName = moduleRun.module.name

    // A module's own failure always wins. A module that does not have one gets `testsDidNotRunFailure` only where both
    // hold:
    // - the root failed before any module's failure was attached; otherwise the build, not the root, left it unrun;
    // - the gate never started the module's run; otherwise its tests have their own outcomes.
    def failureToAttach(rootFailed: Boolean): Option[String] =
      ownFailureRead match {
        case Right(Some(failure)) => Some(failure)
        case Right(None) | Left(RootFailureAttached) => Option.when(rootFailed && moduleRun.isNotEntered)(testsDidNotRunFailure)
      }
  }

  def stillRunningFailure(moduleName: ModuleName): String =
    s"the tests of ${moduleName.value} were still running when Mill's evaluation of the selected modules' tests returned"

  private case object RootFailureAttached

  private final case class CheckedModule[M](module: SelectedModule[M], check: ModuleCheck) {

    def withRunArguments(frameworkArguments: Seq[ScalaTestArgument.Flagged]): Either[Seq[CannotRunReason], ModuleWithRunArguments[M]] =
      check.runArguments(module.name, frameworkArguments).map(ModuleWithRunArguments(module, _))
  }

  private object CheckedModule {

    def from[M](module: SelectedModule[M], checkResult: Either[String, ModuleCheck]): Either[FailedModuleCheck, CheckedModule[M]] =
      checkResult.left.map(message => FailedModuleCheck(module.name, message)).map(CheckedModule(module, _))
  }

  private final case class ModuleWithRunArguments[M](module: SelectedModule[M], runArguments: RunArguments) {

    def name: ModuleName = module.name

    def runnableIn(folder: Path): RunnableModule[M] = RunnableModule(module.handle, module.name, runArguments, folder)
  }
}
