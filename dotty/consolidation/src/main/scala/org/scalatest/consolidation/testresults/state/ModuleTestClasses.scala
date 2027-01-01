package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.events.TestClassName

/**
 * What is known of a module's test classes.
 *
 * @param planned                the test classes that the module is to run. Empty if they are not known.
 * @param assignedWithoutRun     the test classes assigned to a worker in which no run existed
 * @param unreadableAssignments  for each worker whose assigned test classes are unknown, the message that says why
 * @param haltedWhenWorkersEnded true if the build tool had halted on a failure when the module's last worker ended. Empty
 *                               if the workers have not ended.
 * @param runs                   what each of the module's runs says of its test classes
 */
private[state] final case class ModuleTestClasses(
  planned: Option[Set[TestClassName]],
  assignedWithoutRun: Set[TestClassName],
  unreadableAssignments: Vector[String],
  haltedWhenWorkersEnded: Option[Boolean],
  runs: Vector[RunTestClasses]
) {

  /** The planned test classes that no run started on or reported as a suite, ordered by class name. */
  lazy val neitherRanNorReported: Vector[TestClassName] =
    planned.getOrElse(Set.empty).filterNot(testClass => runs.exists(_.ranOrReported(testClass))).toVector.sortBy(_.value)

  def withPlanned(classes: Iterable[TestClassName]): ModuleTestClasses = copy(planned = Some(planned.getOrElse(Set.empty) ++ classes))

  def areKnown: Boolean = planned.nonEmpty

  def workersHaveEnded: Boolean = haltedWhenWorkersEnded.nonEmpty

  /** The planned test classes that are not run, ordered by class name. */
  def notRun: Vector[TestClassNotRun] =
    neitherRanNorReported.filterNot(isUnaccountedFor).flatMap(testClass => notRunReasonOf(testClass).map(TestClassNotRun(testClass, _)))

  /** The message of a failure that names each planned test class that cannot be accounted for, if there are any. */
  def failure: Option[String] = {
    val unaccountedFor = neitherRanNorReported.filter(isUnaccountedFor)
    Option.when(unaccountedFor.nonEmpty)(failureNaming(unaccountedFor))
  }

  private def isUnaccountedFor(testClass: TestClassName): Boolean = unreadableAssignments.nonEmpty && !isAssigned(testClass)

  private def isAssigned(testClass: TestClassName): Boolean = assignedWithoutRun.contains(testClass) || runsAssigned(testClass).nonEmpty

  private def runsAssigned(testClass: TestClassName): Vector[RunTestClasses] = runs.filter(_.isKnownToBeAssigned(testClass))

  /** Empty if the test class was assigned only to workers whose runs completed. */
  private def notRunReasonOf(testClass: TestClassName): Option[NotRunReason] = {
    val assignedRuns = runsAssigned(testClass)
    val hadWorkerWithoutRun = assignedWithoutRun.contains(testClass)
    if (haltedWhenWorkersEnded.contains(true) && !hadWorkerWithoutRun && assignedRuns.forall(_.notRun.contains(testClass)))
      Some(NotRunReason.HaltOnFailure)
    else if (hadWorkerWithoutRun || assignedRuns.isEmpty || !assignedRuns.forall(_.endedNormally))
      Some(NotRunReason.CouldNotStart)
    else
      Option.when(assignedRuns.exists(_.stopped))(NotRunReason.RunStopped)
  }

  private def failureNaming(testClasses: Vector[TestClassName]): String =
    (s"Could not find out which test classes did not run: ${testClasses.map(_.value).mkString(", ")}" +: unreadableAssignments).mkString("\n")
}

private[state] object ModuleTestClasses {

  val none: ModuleTestClasses = ModuleTestClasses(planned = None, Set.empty, Vector.empty, haltedWhenWorkersEnded = None, runs = Vector.empty)
}
