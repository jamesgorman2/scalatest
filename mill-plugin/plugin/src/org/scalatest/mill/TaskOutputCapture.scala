package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.mill.TaskOutputCapture.HeldWrite
import org.scalatest.mill.TaskOutputCapture.Phase

/**
 * Decides what happens to each write that an evaluation of `scalatest/test` makes through its nested tasks or its own
 * streams. By the consolidation's phase, the whole write is held, captured against its node, or shown on the console.
 * A captured write's lines are added in order, and the lines of other writes do not come between them.
 *
 * Lock order: every method takes this capture's lock first, then the consolidation's or the console's.
 */
private[mill] final class TaskOutputCapture(console: TaskOutputConsole) {

  private var phase: Phase = Phase.Holding(Vector.empty)

  def nestedTaskWrote(key: PromptKey, node: OutputNode, capturedLines: Seq[CapturedLine], taskWrite: TaskWrite): Unit =
    synchronized {
      phase match {
        case Phase.Holding(held) => phase = Phase.Holding(held :+ HeldWrite(key, node, capturedLines, taskWrite))
        case Phase.Capturing(consolidation) => node.addTo(consolidation, capturedLines)
        case Phase.Console => console.write(WriteOrigin.NestedTask(key), taskWrite)
      }
    }

  def testCommandWrote(capturedLines: Seq[CapturedLine], taskWrite: TaskWrite): Unit =
    synchronized {
      phase match {
        case Phase.Capturing(consolidation) => OutputNode.Root.addTo(consolidation, capturedLines)
        case Phase.Holding(_) | Phase.Console => console.write(WriteOrigin.TestCommandStreams, taskWrite)
      }
    }

  def consolidationStarted(consolidation: Consolidation): Unit =
    synchronized {
      heldWrites("told that the consolidation started").foreach(held => held.node.addTo(consolidation, held.capturedLines))
      phase = Phase.Capturing(consolidation)
    }

  def testCommandStoppedBeforeTheConsolidationStarted(): Unit =
    synchronized {
      heldWrites("told that scalatest/test stopped before the consolidation started").foreach(held => console.write(WriteOrigin.NestedTask(held.key), held.taskWrite))
      phase = Phase.Console
    }

  /**
   * Sends every later write to the console, then runs `end`, the action that ends the consolidation. A write made
   * while `end` runs, on any thread, goes to the console and never reaches the consolidation.
   */
  def endConsolidation[A](end: => A): A =
    synchronized {
      stopCapturing("asked to end the consolidation")
      end
    }

  /** Sends every later write to the console, and leaves the consolidation open. */
  def testCommandStoppedWithTheConsolidationOpen(): Unit =
    synchronized {
      stopCapturing("told that scalatest/test stopped with the consolidation open")
    }

  private def stopCapturing(event: String): Unit =
    phase match {
      case Phase.Capturing(_) => phase = Phase.Console
      case other => throw new IllegalStateException(s"the capture was $event while ${ other.description }")
    }

  private def heldWrites(event: String): Vector[HeldWrite] =
    phase match {
      case Phase.Holding(held) => held
      case other => throw new IllegalStateException(s"the capture was $event while ${ other.description }")
    }
}

private[mill] object TaskOutputCapture {

  private final case class HeldWrite(key: PromptKey, node: OutputNode, capturedLines: Seq[CapturedLine], taskWrite: TaskWrite)

  private enum Phase(val description: String) {
    case Holding(held: Vector[HeldWrite]) extends Phase("holding writes")
    case Capturing(consolidation: Consolidation) extends Phase("capturing writes")
    case Console extends Phase("showing writes on the console")
  }
}
