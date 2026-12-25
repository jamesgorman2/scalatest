package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.CapturedIO

enum RunOutput {
  case Provided(message: Message)
  case Captured(line: CapturedIO)
}
