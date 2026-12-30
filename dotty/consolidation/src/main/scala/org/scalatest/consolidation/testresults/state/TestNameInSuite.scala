package org.scalatest.consolidation.testresults.state

import org.scalatest.events.{ NodeId, NodePlace, SuiteId, TestName }

private[state] final case class TestNameInSuite(suiteId: SuiteId, testName: TestName)

private[state] object TestNameInSuite {

  def of(id: NodeId): Option[TestNameInSuite] =
    id.places.takeRight(2) match {
      case Vector(NodePlace.Suite(suiteId, _), NodePlace.Test(testName)) => Some(TestNameInSuite(suiteId, testName))
      case _                                                             => None
    }
}
