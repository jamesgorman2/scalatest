package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.events.TestClassName

/**
 * What is known of a module's test classes.
 *
 * @param planned               the test classes that the module was to run
 * @param assignedWithoutRun    the test classes assigned to a worker in which no run existed
 * @param unreadableAssignments for each worker whose assigned test classes are unknown, the message that says why
 * @param runs                  what each of the module's runs says of its test classes
 */
private[state] final case class ModuleTestClasses(
  planned: Set[TestClassName],
  assignedWithoutRun: Set[TestClassName],
  unreadableAssignments: Vector[String],
  runs: Vector[RunTestClasses]
) {

  /**
   * Decides what became of each planned test class that no run ran or reported as a suite.
   *
   * @param halted true if the build tool had halted on a failure when the module's last worker ended
   */
  def decide(halted: Boolean): TestClassesDecision = {
    val neitherRanNorReported = planned.filterNot(testClass => runs.exists(_.ranOrReported(testClass))).toVector.sortBy(_.value)
    val (unaccountedFor, accountedFor) = neitherRanNorReported.partition(isUnaccountedFor)
    TestClassesDecision(
      accountedFor.flatMap(testClass => notRunReasonOf(testClass, halted).map(TestClassNotRun(testClass, _))),
      Option.when(unaccountedFor.nonEmpty)(failureNaming(unaccountedFor))
    )
  }

  private def isUnaccountedFor(testClass: TestClassName): Boolean = unreadableAssignments.nonEmpty && !isAssigned(testClass)

  private def isAssigned(testClass: TestClassName): Boolean = assignedWithoutRun.contains(testClass) || runsAssigned(testClass).nonEmpty

  private def runsAssigned(testClass: TestClassName): Vector[RunTestClasses] = runs.filter(_.isKnownToBeAssigned(testClass))

  /** Empty if the test class was assigned only to workers whose runs completed. */
  private def notRunReasonOf(testClass: TestClassName, halted: Boolean): Option[NotRunReason] = {
    val assignedRuns = runsAssigned(testClass)
    val hadWorkerWithoutRun = assignedWithoutRun.contains(testClass)
    if (halted && !hadWorkerWithoutRun && assignedRuns.forall(_.notRun.contains(testClass)))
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

  val none: ModuleTestClasses = ModuleTestClasses(Set.empty, Set.empty, Vector.empty, Vector.empty)
}

/**
 * @param notRun  the test classes that are not run, ordered by class name
 * @param failure the message of the failure to attach to the module, if some test classes cannot be accounted for
 */
private[state] final case class TestClassesDecision(notRun: Vector[TestClassNotRun], failure: Option[String])
