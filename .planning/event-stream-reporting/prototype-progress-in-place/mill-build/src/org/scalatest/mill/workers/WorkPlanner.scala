package org.scalatest.mill.workers

import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.events.TestClassName
import org.scalatest.mill.arguments.SuiteMatchers
import org.scalatest.mill.workers.WorkPlanFailure.ForkGroupsShareFolders

import java.util.Locale

private[mill] trait WorkPlanner {

  /**
   * Choose the test classes that a module runs, and divide them into fork groups. This uses the same algorithm as Mill
   * 1.3.1's `testForked`.
   *
   * @param module the module, which takes the output of test discovery
   */
  def plan(module: ModuleResultStateBuilder): Either[WorkPlanFailure, WorkPlan]
}

private[mill] object WorkPlanner {

  /**
   * @param testForkGrouping      the test classes of each of the module's fork groups
   * @param suiteMatchers         the suite matchers that choose which test classes run
   * @param testDiscovery         the module's test discovery, or `None` to run every test class that `suiteMatchers` match
   * @param filesystemIgnoresCase whether two folder names that differ only in case name one folder
   */
  final class Impl(
    testForkGrouping:      Seq[Seq[TestClassName]],
    suiteMatchers:         SuiteMatchers,
    testDiscovery:         Option[TestDiscovery],
    filesystemIgnoresCase: Boolean,
  ) extends WorkPlanner {

    def plan(module: ModuleResultStateBuilder): Either[WorkPlanFailure, WorkPlan] =
      nonEmptyForkGroups(module) match {
        case Seq() => Right(WorkPlan(Nil))
        case Seq((forkGroup, testClasses)) => Right(WorkPlan(Seq(onlyForkGroup(forkGroup, testClasses))))
        case several => inFoldersOfTheirOwn(several)
      }

    private def nonEmptyForkGroups(module: ModuleResultStateBuilder): Seq[(ForkGroup, Seq[TestClassName])] = {
      val discovered = testDiscovery.map(_.discover(module))
      testForkGrouping
        .map(_.filter(testClass => suiteMatchers.matches(testClass) && discovered.forall(_.contains(testClass))))
        .zipWithIndex
        .collect { case (testClasses, position) if testClasses.nonEmpty => ForkGroup.at(position) -> testClasses }
    }

    private def onlyForkGroup(forkGroup: ForkGroup, testClasses: Seq[TestClassName]): ForkGroupWork =
      ForkGroupWork(forkGroup, ForkGroupLabel.of(0, 1), os.sub, testClasses)

    private def inFoldersOfTheirOwn(forkGroups: Seq[(ForkGroup, Seq[TestClassName])]): Either[WorkPlanFailure, WorkPlan] = {
      val work = forkGroups.zipWithIndex.map { case ((forkGroup, testClasses), index) =>
        val label = ForkGroupLabel.of(index, forkGroups.size)
        ForkGroupWork(forkGroup, label, folderOf(testClasses, label), testClasses)
      }
      // Mill's `testForked` also fails when two fork groups share a folder: the second group's worker cannot start.
      sharedFolders(work).toLeft(WorkPlan(work))
    }

    private def sharedFolders(forkGroups: Seq[ForkGroupWork]): Option[ForkGroupsShareFolders] = {
      val folderOnDisk: String => String = if (filesystemIgnoresCase) _.toLowerCase(Locale.ROOT) else identity
      val shared = forkGroups
        .groupBy(_.outputDirectory.segments.map(folderOnDisk))
        .values
        .filter(_.size > 1)
        .toSeq
        .sortBy(_.head.forkGroup.position)
        .map(sharing => SharedFolder(sharing.map(_.forkGroup), sharing.head.outputDirectory))
      Option.when(shared.nonEmpty)(new ForkGroupsShareFolders(shared, forkGroups.flatMap(_.testClasses).toSet))
    }
  }

  private def folderOf(testClasses: Seq[TestClassName], label: ForkGroupLabel): os.SubPath =
    // Copy Mill 1.3.1's `testForked` folder names, so fork groups share a folder exactly where they would under Mill.
    testClasses match {
      case Seq(single) => folderNamed(single.value)
      case multiple => folderNamed(s"group-${label.value}-${multiple.head.value}")
    }

  // A class name from the module's `testForkGrouping` is not checked. `os.sub / name` throws for a name that contains `/`
  // or is empty, `.` or `..`, but on Windows a name containing `\` or a drive would still name a folder outside the
  // module directory.
  private def folderNamed(name: String): os.SubPath = {
    val folder = os.sub / name
    require(os.FilePath(name) == folder, s"`$name` must name one folder")
    folder
  }
}
