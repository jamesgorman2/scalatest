package org.scalatest.mill.command

import mill.api.*
import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.testresults.state.{BuildTool, ConsolidatedTestResultState, ConsolidatedTestResultStateBuilder, NodeResultState}
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.{ConsolidationArguments, TestArguments}
import org.scalatest.mill.arguments.TestArguments.testAndSuiteFilterArgs
import org.scalatest.mill.evaluation.{MillTaskEvaluator, TaskEvaluator}
import org.scalatest.mill.modules.{MillModuleResolver, ModuleResolver, ModuleSelectors, SelectedModule}
import org.scalatest.mill.output.files.{FileWriter, OutputFileFailure}
import org.scalatest.mill.output.{MonotonicTickScheduler, OutputCapture, ProgressOutput, ResultWriters, TickScheduler}
import org.scalatest.mill.workers.FilesystemCase

import java.io.BufferedWriter
import java.nio.charset.Charset
import java.time.Instant
import scala.util.Using

/**
 * @param buildTool            the build tool that the consolidation names
 * @param workspaceRoot        the root of the user's build. A relative `-f` path resolves against it.
 * @param moduleTestOutputRoot the command's own `Task.dest`, which Mill empties before each run. The files of each
 *                             module's test workers go in a subfolder of it.
 * @param tickScheduler        gives progress output the time, and runs its ticks
 * @param openFile             create the file of an `-f`, whose path must not exist, and open it
 */
private[mill] final class ScalatestCommand(
  buildTool:            BuildTool,
  createModuleResolver: SelectedModule.Settings => ModuleResolver,
  taskEvaluator:        TaskEvaluator,
  now:                  () => Instant,
  outputCapture:        OutputCapture,
  workspaceRoot:        os.Path,
  moduleTestOutputRoot: os.Path,
  tickScheduler:        TickScheduler,
  openFile:             os.Path => BufferedWriter,
) {

  def run(consolidationArguments: ConsolidationArguments, testArguments: Arguments.Parsed): Either[ScalatestCommandException, Unit] =
    for {
      _ <- consolidationArguments.validate
      (fileHandles, progressOutput, resultWriters) <-
        consolidationArguments.writers(outputCapture.stdout, workspaceRoot, tickScheduler, openFile)
      _ <- TestArguments.validate(testArguments)
      settings = SelectedModule.Settings(
        testArguments = testArguments,
        moduleTestOutputRoot = moduleTestOutputRoot,
        filesystemIgnoresCase = FilesystemCase.ignored(testWith = moduleTestOutputRoot),
        haltOnFailure = consolidationArguments.haltOnFailure,
      )
      moduleSelectors = ModuleSelectors(
        selectors = consolidationArguments.moduleSelectorArguments,
        haltOnFailure = consolidationArguments.haltOnFailure,
        moduleResolver = createModuleResolver(settings),
      )
      _ <- BuildCtx.withFilesystemCheckerDisabled(
        Using.resource(fileHandles)(_ =>
          Using.resource(progressOutput) { _ =>
            val commandResult = for {
              _ <- fileHandles.clear()
              result <- runTests(moduleSelectors, testArguments.testAndSuiteFilterArgs, progressOutput, resultWriters)
              unwrittenFiles = resultWriters.write(result)
              _ <- failureOf(result, unwrittenFiles).toLeft(())
            } yield {
              ()
            }
            progressOutput.throwKeptError()
            commandResult
          }
        )
      )
    } yield {
      ()
    }

  private def runTests(
    moduleSelectors:        ModuleSelectors,
    testAndSuiteFilterArgs: Seq[String],
    progressOutput:         ProgressOutput,
    resultWriters:          ResultWriters,
  ): Either[ScalatestCommandException, ConsolidatedTestResultState] = {
    val consolidation = ConsolidatedTestResultStateBuilder.start(buildTool, now)
    val testsRun = outputCapture.root(consolidation) { capturingLogger =>
      moduleSelectors(taskEvaluator, consolidation).flatMap { selectedModules =>
        progressOutput.start(consolidation).flatMap(_ => selectedModules.runTests(capturingLogger))
      }
    }
    consolidation.end()
    val finalState = consolidation.state
    val result = for {
      _ <- testsRun
      _ <- requireMatchedTests(finalState, testAndSuiteFilterArgs)
    } yield {
      finalState
    }
    result match {
      case Right(_) =>
        progressOutput.end(finalState)
      case Left(_) =>
        progressOutput.endWithoutResult(finalState)
        resultWriters.endWithoutResult()
        outputCapture.writeToConsole(finalState)
    }
    result
  }

  private def requireMatchedTests(result: ConsolidatedTestResultState, testAndSuiteFilterArgs: Seq[String]): Either[ScalatestCommandException, Unit] = {
    val noTestsMatched = result.modules.nonEmpty && result.modules.forall(_.outcome.contains(NodeResultState.NoTestsMatched))
    Either.cond(
      !noTestsMatched || result.attachments.failures.nonEmpty,
      (),
      ScalatestCommandException.NoTestsMatched(testAndSuiteFilterArgs),
    )
  }

  private def failureOf(result: ConsolidatedTestResultState, unwrittenFiles: Seq[OutputFileFailure]): Option[ScalatestCommandException] =
    Option.when(result.failed || unwrittenFiles.nonEmpty)(
      ScalatestCommandException.ConsolidationFailed(
        rootFailed = result.attachments.failures.nonEmpty,
        modules = result.modules.filter(_.failed).map(_.name),
        unwrittenFiles = unwrittenFiles,
      )
    )
}

private[mill] object ScalatestCommand {

  def run(evaluator: Evaluator, ctx: TaskCtx)(
    arguments: Either[ScalatestCommandException, (ConsolidationArguments, Arguments.Parsed)]
  ): Result[Unit] =
    arguments
      .flatMap { (consolidationArguments, testArguments) =>
        new ScalatestCommand(
          buildTool = BuildTool("Mill", BuildInfo.millVersion),
          createModuleResolver = settings => MillModuleResolver.from(evaluator, new SelectedModule.Impl(_, settings)),
          taskEvaluator = new MillTaskEvaluator(evaluator),
          now = () => Instant.now(),
          outputCapture = new OutputCapture(ctx.log, Charset.defaultCharset()),
          workspaceRoot = BuildCtx.workspaceRoot,
          moduleTestOutputRoot = ctx.dest,
          tickScheduler = new MonotonicTickScheduler,
          openFile = FileWriter.openNew,
        ).run(consolidationArguments, testArguments)
      }
      .fold(failure => Result.Failure(failure.message), _ => Result.Success(()))
}
