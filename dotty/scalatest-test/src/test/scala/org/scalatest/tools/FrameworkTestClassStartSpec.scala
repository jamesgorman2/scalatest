package org.scalatest.tools

import org.scalatest.DoNotDiscover
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEventLogEvent
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

final class FrameworkTestClassStartSpec extends AnyFreeSpec with Matchers with TestEventLogRuns {

  import FrameworkTestClassStartSpec.*

  private def startsReportedByARunGiven(testClass: TestClassName): Vector[TestEventLogEvent.TestClassStarting] =
    decoded(eventLogLinesOf(runByScalaTestRunnerWhoseTaskMayThrow(testClass.value, withEventLog = true)))
      .collect { case starting: TestEventLogEvent.TestClassStarting => starting }

  "A build tool's run" - {
    "given a test class that does not exist" - {
      "does not report that it starts on a test class" in {
        startsReportedByARunGiven(TestClassName("samples.NoSuchSuite")) shouldBe empty
      }
    }

    "given a test class that has neither a public no-argument constructor nor `@WrapWith`" - {
      "does not report that it starts on a test class" in {
        startsReportedByARunGiven(TestClassName(classOf[SuiteOfNamedLedger].getName)) shouldBe empty
      }
    }
  }
}

private[tools] object FrameworkTestClassStartSpec {

  @DoNotDiscover
  final class SuiteOfNamedLedger(ledgerName: String) extends AnyFunSuite
}
