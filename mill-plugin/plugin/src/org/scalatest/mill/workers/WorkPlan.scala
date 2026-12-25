package org.scalatest.mill.workers

import org.scalatest.consolidation.ForkGroup
import org.scalatest.events.TestClassName

private[mill] final case class WorkPlan(forkGroups: Seq[ForkGroupWork]) {

  def isEmpty: Boolean = forkGroups.isEmpty

  def testClassCount: Int = forkGroups.map(_.testClasses.size).sum
}

private[mill] final case class ForkGroupWork(
  forkGroup:       ForkGroup,
  label:           ForkGroupLabel,
  outputDirectory: os.SubPath,
  testClasses:     Seq[TestClassName],
)
