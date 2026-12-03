package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/**
 * The test command of `world`, run on the modules that `selectors` name, writing its JSON output to `report`. Run it
 * once: running it freezes the build of `world`.
 */
private[mill] final class TestCommandInvocation(world: TestCommandWorld, selectors: Seq[String], report: String) {

  def run(): Either[TestCommandFailure, Unit] = world.testCommand.executeWritingJsonOutput(world.outputFiles.pathOf(report), selectors)

  def runWhileTheEvaluationThrows(thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeEvaluation(ThrowingTestCommandBuild.evaluationThrowing(_, thrown))
    run()
  }

  def runWhileCheckingAModuleForItsOwnFailureThrows(module: ModuleName, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeEvaluation(ThrowingTestCommandBuild.failureReadThrowing(_, module, thrown))
    run()
  }
}
