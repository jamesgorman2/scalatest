package org.scalatest.mill.workers

import org.scalatest.consolidation.ForkGroup
import org.scalatest.mill.EnglishList

private[mill] enum WorkPlanFailure {
  case ForkGroupsShareFolders(sharing: Seq[SharedFolder])

  def message: String =
    this match {
      case ForkGroupsShareFolders(sharing) => sharing.map(_.message).mkString("; ")
    }

  def moduleMessage: String = s"Could not run the tests: $message"
}

private[mill] final case class SharedFolder(forkGroups: Seq[ForkGroup], folder: os.SubPath) {

  def message: String =
    s"fork groups ${EnglishList.of(forkGroups.map(_.position.toString))} share the folder $folder"
}
