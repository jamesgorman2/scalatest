package org.scalatest.mill.workers

import org.scalatest.consolidation.ForkGroup
import org.scalatest.events.TestClassName
import org.scalatest.mill.EnglishList

private[mill] enum WorkPlanFailure {
  case ForkGroupsShareFolders(sharing: Seq[SharedFolder], testClasses: Set[TestClassName])

  /** The test classes of every fork group in the plan that failed. */
  def testClasses: Set[TestClassName]

  def message: String =
    this match {
      case ForkGroupsShareFolders(sharing, _) => sharing.map(_.message).mkString("; ")
    }

  def moduleMessage: String = s"Could not run the tests: $message"
}

private[mill] final case class SharedFolder(forkGroups: Seq[ForkGroup], folder: os.SubPath) {

  def message: String =
    s"fork groups ${EnglishList.of(forkGroups.map(_.position.toString))} share the folder $folder"
}
