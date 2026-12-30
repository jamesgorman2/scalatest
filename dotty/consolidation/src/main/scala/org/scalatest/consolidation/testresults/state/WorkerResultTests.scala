package org.scalatest.consolidation.testresults.state

import scala.collection.immutable.VectorMap
import org.scalatest.consolidation.WorkerResultEntry
import org.scalatest.events.NodeId
import org.scalatest.events.NodePlace
import org.scalatest.events.StructureNode
import org.scalatest.events.TestClassName

/**
 * What the worker's result adds to what a lost test event log says ran.
 *
 * @param testClasses the test classes that the result names
 * @param tests       the registered tests that the result names, other than ignored tests and tests that the log shows
 *                    running
 */
private[state] final case class WorkerResultTests(testClasses: Set[TestClassName], tests: Set[NodeId])

private[state] object WorkerResultTests {

  val none: WorkerResultTests = WorkerResultTests(Set.empty, Set.empty)

  def of(structure: VectorMap[NodeId, StructureNode], executions: RecordedExecutions, entries: Vector[WorkerResultEntry]): WorkerResultTests = {
    val textsByTestClass = entries.groupMap(_.testClass)(_.text).view.mapValues(_.toSet).toMap
    val textsByTopLevelSuite = structure.values.collect {
      case StructureNode.Suite(id, None, _, _, _, _, Some(testClass)) => id -> textsByTestClass.getOrElse(testClass, Set.empty)
    }.toMap
    def isNamed(test: NodeId): Boolean = textsByTopLevelSuite.get(topLevelSuiteOf(test)).exists(texts => textInResult(test).exists(texts))
    val tests = structure.values.collect {
      case test: StructureNode.Test if !test.ignored && !executions.contains(test.id) && isNamed(test.id) => test.id
    }
    WorkerResultTests(textsByTestClass.keySet, tests.toSet)
  }

  private def topLevelSuiteOf(node: NodeId): NodeId = NodeId(node.places.take(1))

  // An entry's text cannot be split into a suite ID and a test name, because both can contain a full stop.
  private def textInResult(test: NodeId): Option[String] =
    RunSuitesBuilder.attributionKeyOf(test).map { case AttributionKey(suiteId, testName) =>
      test.places.head match {
        case NodePlace.Suite(topLevelSuiteId, _) if topLevelSuiteId == suiteId => testName.value
        case _                                                                 => s"${suiteId.value}.${testName.value}"
      }
    }
}
