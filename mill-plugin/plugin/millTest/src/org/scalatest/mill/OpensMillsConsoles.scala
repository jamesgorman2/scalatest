package org.scalatest.mill

import org.scalatest.BeforeAndAfterEach
import org.scalatest.Suite

/** Closes each console that a test opened, after the test. */
trait OpensMillsConsoles extends BeforeAndAfterEach { this: Suite =>

  private var consoles: Vector[MillsConsole] = Vector.empty

  protected def openConsole(terminal: Terminal = Terminal.withTickerOff): MillsConsole = {
    val console = new MillsConsole(terminal)
    consoles :+= console
    console
  }

  override protected def afterEach(): Unit =
    try {
      consoles.foreach(_.close())
      consoles = Vector.empty
    } finally {
      super.afterEach()
    }
}
