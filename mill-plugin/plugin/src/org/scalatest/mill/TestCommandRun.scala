package org.scalatest.mill

import java.nio.file.Path
import java.time.Instant
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/**
 * The test command's steps, in the order it takes them: parse its arguments, delete its output files, select the test
 * modules, check them, clear their folders, run them, end the consolidation and write its outputs.
 *
 * @param workspaceRoot the folder a relative output file path resolves against
 * @param clearedModuleFolder removes a module's folder with all it holds, creates it again, empty, and gives its path
 * @param stdout writes a line to stdout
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
    val (jvmModules, otherModules) = selection.modules.partition(_.isJvm)
    val checkResults = build.check(jvmModules)
    // A module whose check failed is not a module the test command cannot run: its failure alone does not stop the
    // other modules' tests.
    val (failedChecks, checkedModules) = jvmModules.partitionMap { module =>
      checkResults(module).left.map(message => FailedModuleCheck(module.name, message)).map(check => module -> check)
    }
    val (jvmModuleReasons, runnableModules) = checkedModules.partitionMap { case (module, check) =>
      check.runArguments(module.name, commandArguments.frameworkArguments).map(runArguments => module -> runArguments)
    }
    val cannotRunReasons = otherModules.map(module => CannotRunReason.NotJvm(module.name)) ++ jvmModuleReasons.flatten
    if (cannotRunReasons.nonEmpty)
      Left(TestCommandFailure.CannotRunModules(cannotRunReasons.sortBy(_.module.value), failedChecks.sortBy(_.module.value)))
    else
      runTests(commandArguments, outputFiles, selection, runnableModules, failedChecks)
  }

  private def runTests(
      commandArguments: TestCommandArguments,
      outputFiles: ConsolidatedOutputFiles,
      selection: SelectedModules[M],
      runnableModules: Seq[(SelectedModule[M], RunArguments)],
      failedChecks: Seq[FailedModuleCheck]
  ): Either[TestCommandFailure, Unit] = {
    val moduleFolders = build.allowingWritesAnywhere(selection.modules.map(module => module.name -> clearedModuleFolder(module.name)).toMap)
    val stdoutCharacters = commandArguments.stdoutCharacters
    val stdoutWriter = Option.when(stdoutCharacters.writesHumanReadableOutput)(stdoutCharacters.humanReadableWriter(stdout))
    val consolidation = Consolidation.start(selection.moduleSelectors, buildTool, now)
    failedChecks.foreach(failedCheck => consolidation.addModuleFailure(failedCheck.module, failedCheck.message))
    val modulesToRun = runnableModules.map { case (module, runArguments) => RunnableModule(module, runArguments, moduleFolders(module.name)) }
    val runFailures = build.run(modulesToRun, commandArguments.classGlobs, consolidation)
    // Where a module's run fails, or the build skips it because something upstream of it failed, the run attaches no
    // failure to its module, so the test command attaches it here.
    modulesToRun.foreach(module => runFailures(module).foreach(failure => consolidation.addModuleFailure(module.name, failure)))
    val endedState = consolidation.end()
    consolidation.write(stdoutWriter.toVector ++ outputFiles.writers)
    outputFiles.writeFailure.toLeft(()).flatMap { _ =>
      if (endedState.failed)
        Left(TestCommandFailure.ModulesFailed(consolidation.modulesFailingTheTestCommand))
      else
        Right(())
    }
  }
}
