package org.scalatest.tools

import org.scalatest.DoNotDiscover
import org.scalatest.events.TestClassName
import org.scalatest.events.TestEventLogEvent
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class FrameworkTestClassStartSpec extends AnyWordSpec with Matchers with TestEventLogRuns {

  import FrameworkTestClassStartSpec.*

  private def startsReportedByARunGiven(testClass: TestClassName): Vector[TestEventLogEvent.TestClassStarting] =
    eventLogOfFrameworkRun(Nil) { runner =>
      try execute(runner, testClass.value, new RecordingLogger)
      catch { case _: IllegalArgumentException => () }
    }.collect { case starting: TestEventLogEvent.TestClassStarting => starting }

  "A build tool's run" when {

    "given a test class that does not exist" should {
      "not report that it starts on a test class" in {
        startsReportedByARunGiven(TestClassName("samples.NoSuchSuite")) shouldBe empty
      }
    }

    "given a test class that has neither a public no-argument constructor nor `@WrapWith`" should {
      "not report that it starts on a test class" in {
        startsReportedByARunGiven(TestClassName(classOf[SuiteOfNamedLedger].getName)) shouldBe empty
      }
    }
  }
}

private[tools] object FrameworkTestClassStartSpec {

  @DoNotDiscover
  final class SuiteOfNamedLedger(ledgerName: String) extends AnyFunSuite
}
