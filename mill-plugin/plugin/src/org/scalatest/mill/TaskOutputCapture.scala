package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.mill.TaskOutputCapture.HeldLine
import org.scalatest.mill.TaskOutputCapture.Phase

/**
 * Decides, by the consolidation's phase, whether each line that the test command's nested tasks or its own streams
 * write is held, captured against its node, or shown on the console.
 *
 * Every method takes this capture's lock, before the consolidation's lock or the console's.
 */
private[mill] final class TaskOutputCapture(console: TaskOutputConsole) {

  private var phase: Phase = Phase.Holding(Vector.empty)

  def nestedTaskWrote(key: PromptKey, node: OutputNode, line: CapturedLine, written: WrittenLine): Unit =
    synchronized {
      phase match {
        case Phase.Holding(held) => phase = Phase.Holding(held :+ HeldLine(key, node, line, written))
        case Phase.Capturing(consolidation) => TaskOutputCapture.add(consolidation, node, line)
        case Phase.Console => console.write(LineOrigin.NestedTask(key), written)
      }
    }

  def testCommandWrote(line: CapturedLine, written: WrittenLine): Unit =
    synchronized {
      phase match {
        case Phase.Capturing(consolidation) => consolidation.addRootOutput(line)
        case Phase.Holding(_) | Phase.Console => console.write(LineOrigin.TestCommandStreams, written)
      }
    }

  def consolidationStarted(consolidation: Consolidation): Unit =
    synchronized {
      heldLines("told that the consolidation started").foreach(held => TaskOutputCapture.add(consolidation, held.node, held.line))
      phase = Phase.Capturing(consolidation)
    }

  def testCommandStoppedBeforeTheConsolidationStarted(): Unit =
    synchronized {
      heldLines("told that the test command stopped before the consolidation started").foreach(held => console.write(LineOrigin.NestedTask(held.key), held.written))
      phase = Phase.Console
    }

  /**
   * Runs `end`, the action that ends the consolidation, once every later line goes to the console. A line written
   * while `end` runs, by any thread, never reaches the consolidation.
   */
  def endConsolidation[A](end: => A): A =
    synchronized {
      phase match {
        case Phase.Capturing(_) => phase = Phase.Console
        case other => throw new IllegalStateException(s"the capture was given the consolidation's end while ${ other.description }")
      }
      end
    }

  private def heldLines(event: String): Vector[HeldLine] =
    phase match {
      case Phase.Holding(held) => held
      case other => throw new IllegalStateException(s"the capture was $event while ${ other.description }")
    }
}

private[mill] object TaskOutputCapture {

  private final case class HeldLine(key: PromptKey, node: OutputNode, line: CapturedLine, written: WrittenLine)

  private enum Phase(val description: String) {
    case Holding(held: Vector[HeldLine]) extends Phase("holding lines")
    case Capturing(consolidation: Consolidation) extends Phase("capturing lines")
    case Console extends Phase("showing lines on the console")
  }

  private def add(consolidation: Consolidation, node: OutputNode, line: CapturedLine): Unit =
    node match {
      case OutputNode.Module(module) => consolidation.addModuleOutput(module, line)
      case OutputNode.Root => consolidation.addRootOutput(line)
    }
}
