package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ScalaTestArgument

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
    failedChecks.foreach(failedCheck => consolidation.addModuleFailure(failedCheck.module, failedCheck.message))
    val runnableModules = modulesWithRunArguments.map(module => module.runnableIn(moduleFolders(module.name)))
    val runFailures = build.run(runnableModules, commandArguments.classGlobs, consolidation)
    // Where a module's run fails, or the build skips it because something upstream of it failed, the run attaches no
    // failure to its module, so the test command attaches it here.
    runnableModules.foreach(module => runFailures(module).foreach(failure => consolidation.addModuleFailure(module.name, failure)))
    val ended = consolidation.end()
    // The files come first: each file's writer records its own failure and lets the next run, but an exception from
    // the stdout writer stops every writer after it. Under Mill a console write failure never throws, so an exception
    // from the stdout writer is a defect and escapes uncaught.
    ended.write(outputFiles.writers ++ stdoutWriter.toVector)
    outputFiles.writeFailure.toLeft(()).flatMap { _ =>
      if (ended.state.failed)
        Left(TestCommandFailure.ModulesFailed(consolidation.modulesFailingTheTestCommand))
      else
        Right(())
    }
  }
}

private[mill] object TestCommandRun {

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
