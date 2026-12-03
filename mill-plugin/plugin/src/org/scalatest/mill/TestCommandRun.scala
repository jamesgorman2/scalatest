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
    // Each module's failure is read and attached in a catch of its own, so that a root failure while handling one
    // module's failure does not stop the others being attached.
    def attachModuleFailure(module: ModuleName, failure: => Option[String]): Either[TestCommandRun.RootFailureAttached.type, Unit] =
      TestCommandRun.attachingRootFailure(consolidation)(failure.foreach(message => consolidation.addModuleFailure(module, message)))
    val checkFailureAttachments = failedChecks.map(failedCheck => attachModuleFailure(failedCheck.module, Some(failedCheck.message)))
    val rootFailedAttachingCheckFailures = checkFailureAttachments.contains(Left(TestCommandRun.RootFailureAttached))
    val moduleRuns = modulesWithRunArguments.map(module => new ModuleRun(module.runnableIn(moduleFolders(module.name))))
    val runFailures =
      if (rootFailedAttachingCheckFailures)
        Left(TestCommandRun.RootFailureAttached)
      else
        TestCommandRun.attachingRootFailure(consolidation)(build.run(moduleRuns, commandArguments.classGlobs, consolidation))
    // A module's tests attach no failure when they throw or when the build skips them after an upstream failure, so the
    // test command attaches it here.
    val runFailureAttachments =
      moduleRuns.map(moduleRun => attachModuleFailure(moduleRun.module.name, TestCommandRun.failureOf(moduleRun, runFailures.toOption)))
    val rootFailed = runFailures.isLeft || runFailureAttachments.contains(Left(TestCommandRun.RootFailureAttached))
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

  /** @param runFailures what the build's run gave, or none where it threw or was not called */
  private def failureOf[M](moduleRun: ModuleRun[M], runFailures: Option[RunnableModule[M] => Option[String]]): Option[String] =
    moduleRun.state match {
      case ModuleRun.State.NotEntered => runFailures.flatMap(failureOfModule => failureOfModule(moduleRun.module))
      case ModuleRun.State.Ended(thrown) => thrown.map(ThrownException.errorOf)
      case ModuleRun.State.Running =>
        throw new IllegalStateException(s"the tests of ${moduleRun.module.name.value} were still running when the build's run returned")
    }

  private case object RootFailureAttached

  private def attachingRootFailure[A](consolidation: Consolidation)(step: => A): Either[RootFailureAttached.type, A] =
    try {
      Right(step)
    } catch {
      case NonFatal(thrown) =>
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
