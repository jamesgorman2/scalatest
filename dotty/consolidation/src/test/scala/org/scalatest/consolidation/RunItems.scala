package org.scalatest.consolidation

import org.scalatest.events.BuiltEvent
import org.scalatest.events.BuiltRunItem
import org.scalatest.events.NodeId
import org.scalatest.events.StructureNode
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestRunBuilder
import org.scalatest.events.TestRunPart
import org.scalatest.events.WrittenParts

private[consolidation] object RunItems {

  /** Builds one run. Before the first structure of each top-level suite, adds the report that the run starts on the
    * suite's test class, unless the notation has that report. */
  def builtFrom(parts: TestRunPart*): Vector[BuiltRunItem] = {
    val written = TestRunBuilder.build(parts*).items
    val reportedInNotation = written.collect { case BuiltRunItem.Event(BuiltEvent(_, TestEventLogEvent.TestClassStarting(className), _)) => className }.toSet
    val (items, _) = written.foldLeft((Vector.empty[BuiltRunItem], Set.empty[NodeId])) { case ((before, suitesHeld), item) =>
      topLevelSuiteIn(item) match {
        case Some((suite, testClass)) if !suitesHeld.contains(suite) =>
          val report = Option.when(!reportedInNotation.contains(testClass))(reportOf(testClass))
          (before ++ report :+ item, suitesHeld + suite)
        case _ => (before :+ item, suitesHeld)
      }
    }
    items
  }

  private def topLevelSuiteIn(item: BuiltRunItem): Option[(NodeId, TestClassName)] =
    item match {
      case BuiltRunItem.Event(BuiltEvent(_, TestEventLogEvent.Structure(nodes), _)) =>
        nodes.collectFirst { case StructureNode.Suite(id, _, _, _, _, _, Some(testClass)) => (id, testClass) }
      case _ => None
    }

  private def reportOf(testClass: TestClassName): BuiltRunItem =
    BuiltRunItem.Event(
      BuiltEvent(s"""test class "${testClass.value}" starting""", TestEventLogEvent.TestClassStarting(testClass), WrittenParts.none)
    )
}
