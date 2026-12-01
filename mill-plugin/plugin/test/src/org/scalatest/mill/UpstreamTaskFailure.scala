package org.scalatest.mill

/** The failure that Mill's evaluation gives a module's run where a task upstream of the run fails. */
private[mill] object UpstreamTaskFailure {

  private val moduleRun: String = "the module's run"

  /** The failure, as the walk over the evaluated tasks names it, of a run whose input `failedTask` failed with `error`. */
  def of(failedTask: String, error: String): String =
    new EvaluatedTasks[String](
      Map(failedTask -> TaskOutcome.Failed(error)),
      task => if (task == moduleRun) Seq(failedTask) else Nil,
      task => Option.when(task == failedTask)(TaskName(task))
    ).valueOrFailure(moduleRun).fold(identity, value => throw new IllegalStateException(s"the module's run succeeded, giving $value"))
}
