package org.scalatest.mill.command

import mill.api.*
import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.testresults.state.{BuildTool, ConsolidationState, ConsolidationStateBuilder, NodeOutcome}
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.{ConsolidationArguments, HaltOnFailure, TestArguments}
import org.scalatest.mill.arguments.TestArguments.testAndSuiteFilterArgs
import org.scalatest.mill.evaluation.{MillTaskEvaluator, TaskEvaluator}
import org.scalatest.mill.modules.{MillModuleResolver, ModuleResolver, ModuleSelectors, SelectedModule}
import org.scalatest.mill.output.files.OutputFileFailure
import org.scalatest.mill.output.OutputCapture
import org.scalatest.mill.workers.FilesystemCase

import java.nio.charset.Charset
import java.time.Instant
import scala.util.Using

/**
 * @param buildTool            the build tool that the consolidation names
 * @param moduleResolverFrom   give what resolves a module selector to selected modules with these settings
 * @param taskEvaluator        evaluate the modules' tasks. Its fail-fast must be on exactly where the companion's
 *                             `haltOnFailure` is true.
 * @param now                  give the current time
 * @param outputCapture        capture the output of the command and its tasks
 * @param workspaceRoot        the root of the user's build. A relative `-f` path resolves against it.
 * @param moduleTestOutputRoot the command's own `Task.dest`, which Mill empties before each run. The files of each
 *                             module's test workers go in a subfolder of it.
 */
private[mill] final class ScalatestCommand(
  buildTool:            BuildTool,
  moduleResolverFrom:   SelectedModule.Settings => ModuleResolver,
  taskEvaluator:        TaskEvaluator,
  now:                  () => Instant,
  outputCapture:        OutputCapture,
  workspaceRoot:        os.Path,
  moduleTestOutputRoot: os.Path,
) {

  def run(consolidationArguments: ConsolidationArguments, testArguments: Arguments.Parsed): Either[ScalatestCommandException, Unit] =
    for {
      _ <- consolidationArguments.validate
      (fileHandles, progressWriters, resultWriters) <- consolidationArguments.writers(outputCapture.stdout, workspaceRoot)
      _ <- TestArguments.validate(testArguments)
      settings = SelectedModule.Settings(
        testArguments = testArguments,
        progressWriters = progressWriters,
        moduleTestOutputRoot = moduleTestOutputRoot,
        filesystemIgnoresCase = FilesystemCase.ignored(testWith = moduleTestOutputRoot),
      )
      moduleSelectors = ModuleSelectors(
        selectors = consolidationArguments.moduleSelectorArguments,
        haltOnFailure = ScalatestCommand.haltOnFailure,
        moduleResolver = moduleResolverFrom(settings),
      )
      _ <- BuildCtx.withFilesystemCheckerDisabled(
        Using.resource(fileHandles)(_ =>
          for {
            _ <- fileHandles.clear()
            result <- runTests(moduleSelectors, testArguments.testAndSuiteFilterArgs)
            unwrittenFiles = resultWriters.write(result)
            _ <- failureOf(result, unwrittenFiles).toLeft(())
          } yield {
            ()
          }
        )
      )
    } yield {
      ()
    }

  private def runTests(moduleSelectors: ModuleSelectors, testAndSuiteFilterArgs: Seq[String]): Either[ScalatestCommandException, ConsolidationState] = {
    val consolidation = ConsolidationStateBuilder.start(buildTool, now)
    val testsRun = outputCapture.root(consolidation) { capturingLogger =>
      moduleSelectors(taskEvaluator, consolidation).flatMap(_.runTests(capturingLogger))
    }
    consolidation.end()
    val result = for {
      _ <- testsRun
      _ <- requireMatchedTests(consolidation.state, testAndSuiteFilterArgs)
    } yield {
      consolidation.state
    }
    result.left.foreach(_ => outputCapture.writeToConsole(consolidation.state))
    result
  }

  private def requireMatchedTests(result: ConsolidationState, testAndSuiteFilterArgs: Seq[String]): Either[ScalatestCommandException, Unit] = {
    val noTestsMatched = result.modules.nonEmpty && result.modules.forall(_.outcome.contains(NodeOutcome.NoTestsMatched))
    Either.cond(
      !noTestsMatched || result.attachments.failures.nonEmpty,
      (),
      ScalatestCommandException.NoTestsMatched(testAndSuiteFilterArgs),
    )
  }

  private def failureOf(result: ConsolidationState, unwrittenFiles: Seq[OutputFileFailure]): Option[ScalatestCommandException] =
    Option.when(result.failed || unwrittenFiles.nonEmpty)(
      ScalatestCommandException.ConsolidationFailed(
        rootFailed = result.attachments.failures.nonEmpty,
        modules = result.modules.filter(_.failed).map(_.name),
        unwrittenFiles = unwrittenFiles,
      )
    )
}

private[mill] object ScalatestCommand {

  private val haltOnFailure: HaltOnFailure = false

  def run(evaluator: Evaluator, ctx: TaskCtx)(
    arguments: Either[ScalatestCommandException, (ConsolidationArguments, Arguments.Parsed)]
  ): Result[Unit] =
    arguments
      .flatMap { (consolidationArguments, testArguments) =>
        new ScalatestCommand(
          buildTool = BuildTool("Mill", BuildInfo.millVersion),
          moduleResolverFrom = settings => MillModuleResolver.from(evaluator, new SelectedModule.Impl(_, settings)),
          taskEvaluator = new MillTaskEvaluator(evaluator, failFast = haltOnFailure),
          now = () => Instant.now(),
          outputCapture = new OutputCapture(ctx.log, Charset.defaultCharset()),
          workspaceRoot = BuildCtx.workspaceRoot,
          moduleTestOutputRoot = ctx.dest,
        ).run(consolidationArguments, testArguments)
      }
      .fold(failure => Result.Failure(failure.message), _ => Result.Success(()))
}
