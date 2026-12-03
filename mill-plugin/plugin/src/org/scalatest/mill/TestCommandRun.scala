package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ScalaTestArgument
import scala.util.control.NonFatal

/**
 * @param workspaceRoot the folder a relative output file path resolves against
 * @param clearedModuleFolder removes a module's folder with all it holds, creates it again, empty, and gives its path
 */
private[mill] final class TestCommandRun[M](
    build: TestCommandBuild[M],
    workspaceRoot: Path,
    outputTargetAt: (Path, OutputLetter) => ConsolidatedOutputTarget,
    clearedModuleFolder: ModuleName => Path,
    stdout: String => Unit,
    buildTool: BuildTool,
    lineSeparator: String,
    now: () => Instant
) {

  def execute(arguments: Seq[String]): Either[TestCommandFailure, Unit] =
    for {
      commandArguments <- TestCommandArguments.parse(arguments, workspaceRoot)
      outputFiles = new ConsolidatedOutputFiles(commandArguments.outputFiles, outputTargetAt, lineSeparator, write => build.allowingWritesAnywhere(write))
      _ <- build.allowingWritesAnywhere(outputFiles.delete())
      selection <- build.select(commandArguments.moduleSelectors)
      _ <- checkAndRunTests(commandArguments, outputFiles, selection)
    } yield ()

  private def checkAndRunTests(
      commandArguments: TestCommandArguments,
      outputFiles: ConsolidatedOutputFiles,
      selection: SelectedModules[M]
  ): Either[TestCommandFailure, Unit] = {
    val (jvmModules, otherModules) = selection.all.partition(_.isJvm)
    val checkResults = build.check(jvmModules)
    // A module whose check failed is not a module the test command cannot run: its failure alone does not stop the
    // other modules' tests.
    val (failedChecks, checkedModules) = jvmModules.partitionMap(module => TestCommandRun.CheckedModule.from(module, checkResults(module)))
    val (jvmModuleReasons, modulesWithRunArguments) = checkedModules.partitionMap(_.withRunArguments(commandArguments.frameworkArguments))
    val cannotRunReasons = otherModules.map(module => CannotRunReason.NotJvm(module.name)) ++ jvmModuleReasons.flatten
    if (cannotRunReasons.nonEmpty)
      Left(TestCommandFailure.CannotRunModules(cannotRunReasons.sortBy(_.module.value), failedChecks.sortBy(_.module.value)))
    else
      runTests(commandArguments, outputFiles, selection, modulesWithRunArguments, failedChecks)
  }

  private def runTests(
      commandArguments: TestCommandArguments,
      outputFiles: ConsolidatedOutputFiles,
      selection: SelectedModules[M],
      modulesWithRunArguments: Seq[TestCommandRun.ModuleWithRunArguments[M]],
      failedChecks: Seq[FailedModuleCheck]
  ): Either[TestCommandFailure, Unit] = {
    val moduleFolders = build.allowingWritesAnywhere(selection.all.map(module => module.name -> clearedModuleFolder(module.name)).toMap)
    val stdoutCharacters = commandArguments.stdoutCharacters
    val stdoutWriter = Option.when(stdoutCharacters.writesHumanReadableOutput)(stdoutCharacters.humanReadableWriter(stdout))
    val consolidation = Consolidation.start(selection.moduleSelectors, buildTool, now)
    val gate = new ModuleRunGate
    def attachingRootFailure[A](step: => A): Either[TestCommandRun.RootFailureAttached.type, A] =
      TestCommandRun.attachingRootFailure(consolidation, gate)(step)
    // Each module's failure is attached in a catch of its own, so that a root failure while attaching one module's failure
    // does not stop the others being attached.
    def attachModuleFailure(module: ModuleName, failure: Option[String]): Either[TestCommandRun.RootFailureAttached.type, Unit] =
      attachingRootFailure(failure.foreach(message => consolidation.addModuleFailure(module, message)))
    val checkFailureAttachments = failedChecks.map(failedCheck => attachModuleFailure(failedCheck.module, Some(failedCheck.message)))
    val rootFailedAttachingCheckFailures = checkFailureAttachments.contains(Left(TestCommandRun.RootFailureAttached))
    val moduleRuns = modulesWithRunArguments.map(module => new ModuleRun(module.runnableIn(moduleFolders(module.name)), gate))
    val runFailures =
      if (rootFailedAttachingCheckFailures)
        Left(TestCommandRun.RootFailureAttached)
      else
        attachingRootFailure {
          try {
            build.run(moduleRuns, commandArguments.classGlobs, consolidation)
          } finally {
            gate.close()
          }
        }
    val stillRunning = if (runFailures.isRight) moduleRuns.filter(_.state == ModuleRun.State.Running) else Nil
    stillRunning.foreach(moduleRun => consolidation.addRootFailure(TestCommandRun.stillRunningFailure(moduleRun)))
    gate.awaitEnd(moduleRuns)
    // A module's tests attach no failure when they throw or when the build skips them after an upstream failure, so the
    // test command attaches it here. Every module's failure is read before any is attached, so that a root failure while
    // reading one module's failure reaches every module whose tests never started, whatever order they are read in.
    val failuresRead =
      moduleRuns.map(moduleRun => TestCommandRun.ModuleFailureRead(moduleRun, attachingRootFailure(TestCommandRun.failureOf(moduleRun, runFailures.toOption))))
    val rootFailedBeforeAttaching = runFailures.isLeft || stillRunning.nonEmpty || failuresRead.exists(_.threw)
    val runFailureAttachments =
      failuresRead.map(failureRead => attachModuleFailure(failureRead.module, failureRead.failureToAttach(rootFailedBeforeAttaching)))
    val rootFailed = rootFailedBeforeAttaching || runFailureAttachments.contains(Left(TestCommandRun.RootFailureAttached))
    val ended = consolidation.end()
    // The files come first: a file's writer records its own failure and lets the next writer run, but an exception
    // from the stdout writer stops every writer after it. Mill's console writes never throw, so such an exception is a
    // defect and escapes uncaught.
    ended.write(outputFiles.writers ++ stdoutWriter.toVector)
    outputFiles.writeFailure.toLeft(()).flatMap { _ =>
      if (ended.state.failed)
        Left(TestCommandFailure.NodesFailed(rootFailed, consolidation.modulesFailingTheTestCommand))
      else
        Right(())
    }
  }
}

private[mill] object TestCommandRun {

  /**
   * Called only after the test command has waited for every module run that the gate started to end.
   *
   * @param runFailures what the build's run gave, or none where it threw or was not called
   */
  private def failureOf[M](moduleRun: ModuleRun[M], runFailures: Option[RunnableModule[M] => Option[String]]): Option[String] =
    moduleRun.state match {
      case ModuleRun.State.NotEntered => runFailures.flatMap(failureOfModule => failureOfModule(moduleRun.module))
      case ModuleRun.State.Ended(thrown) => thrown.map(ThrownException.errorOf)
      case ModuleRun.State.Running =>
        throw new IllegalStateException(s"the tests of ${moduleRun.module.name.value} were still running after the test command waited for them to end")
    }

  val testsDidNotRunFailure: String = "the tests did not run, because of a failure attached to the root"

  /** @param ownFailure the module's own failure, if it has one, or the root failure where reading it threw */
  private final case class ModuleFailureRead[M](moduleRun: ModuleRun[M], ownFailure: Either[RootFailureAttached.type, Option[String]]) {

    def module: ModuleName = moduleRun.module.name

    def threw: Boolean = ownFailure.isLeft

    def failureToAttach(rootFailed: Boolean): Option[String] =
      ownFailure match {
        case Right(Some(failure)) => Some(failure)
        case Right(None) | Left(RootFailureAttached) =>
          Option.when(rootFailed && moduleRun.state == ModuleRun.State.NotEntered)(testsDidNotRunFailure)
      }
  }

  private def stillRunningFailure[M](moduleRun: ModuleRun[M]): String =
    s"the tests of ${moduleRun.module.name.value} were still running when Mill's evaluation of the selected modules' tests returned"

  private case object RootFailureAttached

  private def attachingRootFailure[A](consolidation: Consolidation, gate: ModuleRunGate)(step: => A): Either[RootFailureAttached.type, A] =
    try {
      Right(step)
    } catch {
      case NonFatal(thrown) =>
        gate.close()
        consolidation.addRootFailure(ThrownException.errorOf(thrown))
        Left(RootFailureAttached)
    }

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
