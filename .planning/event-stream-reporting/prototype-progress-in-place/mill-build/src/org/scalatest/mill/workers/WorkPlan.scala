package org.scalatest.mill.workers

import org.scalatest.consolidation.ForkGroup
import org.scalatest.events.TestClassName

private[mill] final case class WorkPlan(forkGroups: Seq[ForkGroupWork]) {

  def isEmpty: Boolean = forkGroups.isEmpty

  def testClasses: Seq[TestClassName] = forkGroups.flatMap(_.testClasses)

  def testClassCount: Int = testClasses.size
}

private[mill] final case class ForkGroupWork(
  forkGroup:       ForkGroup,
  label:           ForkGroupLabel,
  outputDirectory: os.SubPath,
  testClasses:     Seq[TestClassName],
)
