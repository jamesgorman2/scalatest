package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Modules
import org.scalatest.mill.tags.Workers

@Modules
@Workers
final class HaltOnFailureAcrossWorkersSpec extends AnyFreeSpec with should.Matchers with ResultFixture {

  // As many workers as this run at once, so two or more can take classes from one fork group's queue.
  private val jobs: Int = 3

  private val failingClass: String = "samples.FailingSuite"

  // At most five of these slow classes start before the failure, so one is still waiting then: each of the three workers
  // can start one as its first class, and each of the two that do not then take the failing class can start one more.
  private val forkGroupOfTheFailingClass: Seq[String] = failingClass +: slowClasses(1 to 6)

  // The worker that sees the failure takes no class from this fork group, so only `scalatest/test` can keep one from
  // running. At most three start before the failure, one in each worker, so one is still waiting then.
  private val otherForkGroup: Seq[String] = slowClasses(7 to 10)

  private def slowClasses(numbers: Range): Seq[String] = numbers.map(number => f"samples.SlowSuite$number%02d")

  private def testForkGrouping(forkGroups: Seq[String]*): String = {
    val groups = forkGroups.map(_.map(testClass => s"\"$testClass\"").mkString("Seq(", ", ", ")"))
    s"def testForkGrouping = Task { Seq(${groups.mkString(", ")}) }"
  }

  private def testClassOf(suite: JsonNode): String = suite("location")("className").str

  private def outcomeOf(node: JsonNode): Option[String] = node.field("outcome").map(_.str)

  "scalatest/test --halt-on-failure" - {
    "stops the worker whose test fails, and leaves test classes of each fork group not run" in {
      val (result, json) = sharedResultBuild.use { build =>
        build.addSuites("FailingSuite", "SlowSuites")
        build.addToTestModule("def testParallelism = true", testForkGrouping(forkGroupOfTheFailingClass, otherForkGroup))
        build.resultAndJsonOutput(
          build.runScalatestTestWithMillArguments(FixtureBuild.jobsArguments(jobs))(
            "core.test",
            "--halt-on-failure",
            "-fJ",
            build.jsonOutputFile.toString
          )
        )
      }
      val (runs, suitesNotRun) = json.node(NodeKind.Module, "core.test").contents.partition(_.kind == NodeKind.Run)
      val testClassesNotRun = suitesNotRun.map(testClassOf)

      withClue(s"${result.debugString}\n$json\n") {
        withClue("the suites and tests that failed or aborted: ") {
          runs.flatMap(_.contents).flatMap(_.nodes).filter(outcomeOf(_).exists(Set("failed", "aborted"))).map(_.name).distinct shouldBe Seq("fails")
        }

        // Mill's queue can give one class to several workers on Windows.
        val runsOfTheFailingClass = runs.filter(_.contents.exists(testClassOf(_) == failingClass))
        withClue("each run of the failing class: ") {
          runsOfTheFailingClass should not be empty
          runsOfTheFailingClass.map(_.contents.last).foreach { lastSuite =>
            testClassOf(lastSuite) shouldBe failingClass
            lastSuite.contents.map(test => (test.name, outcomeOf(test))) shouldBe
              Seq(("fails", Some("failed")), ("follows the failed test", Some("notRun")))
          }
        }

        Seq(forkGroupOfTheFailingClass, otherForkGroup).foreach { testClasses =>
          withClue(s"the test classes not run, of the fork group ${testClasses.mkString(", ")}: ") {
            testClasses.intersect(testClassesNotRun) should not be empty
          }
        }

        (forkGroupOfTheFailingClass ++ otherForkGroup).foreach { testClass =>
          val runCount = runs.count(_.contents.exists(testClassOf(_) == testClass))
          withClue(s"the times that $testClass, which is in $runCount runs, is shown as not run: ") {
            testClassesNotRun.count(_ == testClass) shouldBe (if (runCount > 0) 0 else 1)
          }
        }

        withClue("the outcomes of the runs that did not complete: ") {
          runs.flatMap(outcomeOf).filter(_ != "stopped") shouldBe empty
        }
      }
    }
  }
}
