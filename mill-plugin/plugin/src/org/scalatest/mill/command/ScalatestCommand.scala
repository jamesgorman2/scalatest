package org.scalatest.mill.command

import mill.api.*
import mill.scalatest.{LivePrompt, ProgressLineLogger}
import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.testresults.state.{BuildTool, ConsolidatedTestResultState, ConsolidatedTestResultStateBuilder, NodeResultState}
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.{ConsolidationArguments, TestArguments}
import org.scalatest.mill.arguments.TestArguments.testAndSuiteFilterArgs
import org.scalatest.mill.evaluation.{MillTaskEvaluator, TaskEvaluator}
import org.scalatest.mill.modules.{MillModuleResolver, ModuleResolver, ModuleSelectors, SelectedModule}
import org.scalatest.mill.output.files.{FileWriter, OutputFileFailure}
import org.scalatest.mill.output.{MonotonicTickScheduler, OutputCapture, ProgressLine, ProgressOutput, TickScheduler}
import org.scalatest.mill.workers.FilesystemCase

import java.io.BufferedWriter
import java.nio.charset.Charset
import java.time.Instant
import scala.util.Using

/**
 * @param buildTool            the build tool that the consolidation names
 * @param log                  the command's own `Task.log`
 * @param charset              the charset of the output that is captured
 * @param workspaceRoot        the root of the user's build. A relative `-f` path resolves against it.
 * @param moduleTestOutputRoot the command's own `Task.dest`, which Mill empties before each run. The files of each
 *                             module's test workers go in a subfolder of it.
 * @param tickScheduler        gives progress output the time, and runs its ticks
 * @param openFile             create and open a new file at the path of an `-f`
 */
private[mill] final class ScalatestCommand(
  buildTool:            BuildTool,
  createModuleResolver: SelectedModule.Settings => ModuleResolver,
  taskEvaluator:        TaskEvaluator,
  now:                  () => Instant,
  log:                  Logger,
  charset:              Charset,
  workspaceRoot:        os.Path,
  moduleTestOutputRoot: os.Path,
  tickScheduler:        TickScheduler,
  openFile:             os.Path => BufferedWriter,
) {

  private val logWithProgressLine: ProgressLineLogger = new ProgressLineLogger(log)

  private val outputCapture: OutputCapture = new OutputCapture(logWithProgressLine, charset)

  // If Mill's ticker is on but Mill cannot redraw its prompt, Mill prints the whole prompt to stderr every 60 seconds. Do not
  // add the progress line there, because Mill would print it too.
  private val progressLine: Option[ProgressLine] = Option.when(LivePrompt.isDrawnBy(log))(logWithProgressLine)

  def run(consolidationArguments: ConsolidationArguments, testArguments: Arguments.Parsed): Either[ScalatestCommandException, Unit] =
    for {
      _ <- consolidationArguments.validate
      (fileHandles, progressOutput, resultWriters) <-
        consolidationArguments.writers(outputCapture.stdout, progressLine, workspaceRoot, tickScheduler, openFile)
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
              result <- runTests(moduleSelectors, testArguments.testAndSuiteFilterArgs, progressOutput)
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
          log = ctx.log,
          charset = Charset.defaultCharset(),
          workspaceRoot = BuildCtx.workspaceRoot,
          moduleTestOutputRoot = ctx.dest,
          tickScheduler = new MonotonicTickScheduler,
          openFile = FileWriter.openNew,
        ).run(consolidationArguments, testArguments)
      }
      .fold(failure => Result.Failure(failure.message), _ => Result.Success(()))
}
