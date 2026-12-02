package org.scalatest.mill

/** The failure that Mill's evaluation gives a module's run where a task upstream of the run fails. */
private[mill] object UpstreamTaskFailure {

  def of(failedTask: TaskName, error: String): String = FailedTask(Some(failedTask), error).line
}
