package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/** The test command of `world`, run on the modules that `selectors` name, writing its JSON output to `report`. */
private[mill] final class TestCommandInvocation(world: TestCommandWorld, selectors: Seq[String], report: String) {

  def run(): Either[TestCommandFailure, Unit] = world.testCommand.execute((selectors :+ "-fJ" :+ world.outputFiles.pathOf(report).toString)*)

  def runWhileTheEvaluationThrows(thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeEvaluation(ThrowingTestCommandBuild.evaluationThrowing(_, thrown))
    run()
  }

  def runWhileReadingTheFailureOfThrows(module: ModuleName, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeEvaluation(ThrowingTestCommandBuild.failureReadThrowing(_, module, thrown))
    run()
  }
}
