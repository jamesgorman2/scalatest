package org.scalatest.tools

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.tools.scalasbt.SampleSuite
import org.scalatest.tools.scalasbt.SuiteWithNestedSuites
import sbt.testing.EventHandler
import sbt.testing.NestedTestSelector
import sbt.testing.SuiteSelector
import sbt.testing.TaskDef
import sbt.testing.TestSelector

final class FrameworkSuiteTestArgumentSpec extends AnyFreeSpec with Matchers with TestEventLogRuns {

  private val sampleSuite = classOf[SampleSuite].getName
  private val nestingSuite = classOf[SuiteWithNestedSuites].getName

  private val everyTestOfNestingSuite = Vector(
    "nested 1 test 1", "nested 1 test 2", "nested 1 test 3",
    "nested 2 test 1", "nested 2 test 2", "nested 2 test 3",
    "test 1", "test 2", "test 3"
  )

  private def testsRunBy(arguments: String*): Map[String, Vector[String]] = {
    val runner = frameworkRunner(arguments)
    try Vector(sampleSuite, nestingSuite).map(suiteClassName => suiteClassName -> testsRunIn(runner, suiteClassName)).toMap
    finally runner.done()
  }

  private def testsRunIn(runner: sbt.testing.Runner, suiteClassName: String): Vector[String] = {
    var testNames = Vector.empty[String]
    // A task that is explicitly specified leaves out the nested suites' tests, whatever the arguments select.
    val task = new TaskDef(suiteClassName, subclassFingerprint, false, Array(new SuiteSelector))
    val eventHandler: EventHandler = event =>
      event.selector match {
        case test: TestSelector => testNames :+= test.testName
        case test: NestedTestSelector => testNames :+= test.testName
        case _ =>
      }
    runner.tasks(Array(task)).foreach(_.execute(eventHandler, Array(new RecordingLogger)))
    testNames
  }

  "A build tool's run" - {

    "given no test of any one suite" - {
      "runs every test of every suite" in {
        testsRunBy() shouldBe Map(
          sampleSuite -> Vector("test 1", "test 2", "test 3"),
          nestingSuite -> everyTestOfNestingSuite
        )
      }
    }

    "given a test name for one suite" - {
      "runs only that test of the suite, and every test of the others" in {
        testsRunBy("--suite-test", sampleSuite, "-t", "test 2") shouldBe Map(
          sampleSuite -> Vector("test 2"),
          nestingSuite -> everyTestOfNestingSuite
        )
      }
    }

    "given two test names for one suite" - {
      "runs both tests of the suite" in {
        testsRunBy("--suite-test", sampleSuite, "-t", "test 1", "--suite-test", sampleSuite, "-t", "test 3")(sampleSuite) shouldBe
          Vector("test 1", "test 3")
      }
    }

    "given a test name substring for one suite" - {
      "runs only the tests of the suite whose names contain it" in {
        testsRunBy("--suite-test", sampleSuite, "-z", "st 3")(sampleSuite) shouldBe Vector("test 3")
      }
    }

    "given a test name substring for every suite and a test name for one suite" - {
      "runs the tests of that suite that either selects, and the tests of the others that the substring selects" in {
        testsRunBy("-z", "st 1", "--suite-test", sampleSuite, "-t", "test 3") shouldBe Map(
          sampleSuite -> Vector("test 1", "test 3"),
          nestingSuite -> Vector("test 1")
        )
      }
    }

    "given a test name for a suite that is not run" - {
      "runs every test of every suite it runs" in {
        testsRunBy("--suite-test", "samples.NotRunSpec", "-t", "test 2") shouldBe testsRunBy()
      }
    }

    "given a test name for a suite that nests others" - {
      "leaves out the nested suites' tests, as a test name for every suite does" in {
        val testsRun = testsRunBy("--suite-test", nestingSuite, "-t", "test 2")(nestingSuite)
        testsRun shouldBe Vector("test 2")
        testsRun shouldBe testsRunBy("-t", "test 2")(nestingSuite)
      }
    }
  }
}
