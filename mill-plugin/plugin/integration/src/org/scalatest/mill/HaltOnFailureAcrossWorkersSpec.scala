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

  // These come before the failing class in order of name, the order in which a worker takes every class after its first,
  // so the worker that takes the failing class has usually run another class before it. On Windows a worker takes its
  // first class in that order too, so there is one of these for each worker.
  private val earlySlowClasses: Seq[String] = (1 to jobs).map(number => s"samples.EarlySlowSuite$number")

  // At most five of the six slow classes after the failing class start before the failure, so one is still waiting then:
  // each of the three workers can start one as its first class, and each of the two that do not then take the failing
  // class can start one more.
  private val forkGroupOfTheFailingClass: Seq[String] = (earlySlowClasses :+ failingClass) ++ slowClasses(1 to 6)

  // The worker that sees the failure takes no class from this fork group, so only `scalatest/test` can keep one from
  // running. At most three start before the failure, one in each worker, so one is still waiting then.
  private val otherForkGroup: Seq[String] = slowClasses(7 to 10)

  private def slowClasses(numbers: Range): Seq[String] = numbers.map(number => f"samples.SlowSuite$number%02d")

  private def testForkGrouping(forkGroups: Seq[String]*): String = {
    val groups = forkGroups.map(_.map(testClass => s"\"$testClass\"").mkString("Seq(", ", ", ")"))
    s"def testForkGrouping = Task { Seq(${groups.mkString(", ")}) }"
  }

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
      val testClassesNotRun = suitesNotRun.map(_.className)

      withClue(s"${result.debugString}\n$json\n") {
        withClue("the suites and tests that failed or aborted: ") {
          runs.flatMap(_.contents).flatMap(_.nodes).filter(_.outcome.exists(Set("failed", "aborted"))).map(_.name).distinct shouldBe Seq("fails")
        }

        // Mill's queue can give one class to several workers on Windows.
        val runsOfTheFailingClass = runs.filter(_.contents.exists(_.className == failingClass))
        withClue("each run of the failing class: ") {
          runsOfTheFailingClass should not be empty
          runsOfTheFailingClass.foreach { run =>
            val (failingSuites, otherSuites) = run.contents.partition(_.className == failingClass)
            failingSuites should have size 1
            val failingSuite = failingSuites.head
            failingSuite.contents.map(test => (test.name, test.outcome)) shouldBe
              Seq(("fails", Some("failed")), ("follows the failed test", Some("notRun")))
            withClue("the classes that had not ended when the failing class started: ") {
              otherSuites.filter(_.endedAt > failingSuite.startedAt).map(_.className) shouldBe empty
            }
          }
        }

        Seq(forkGroupOfTheFailingClass, otherForkGroup).foreach { testClasses =>
          withClue(s"the test classes not run, of the fork group ${testClasses.mkString(", ")}: ") {
            testClasses.intersect(testClassesNotRun) should not be empty
          }
        }

        (forkGroupOfTheFailingClass ++ otherForkGroup).foreach { testClass =>
          val runCount = runs.count(_.contents.exists(_.className == testClass))
          withClue(s"the times that $testClass, which is in $runCount runs, is shown as not run: ") {
            testClassesNotRun.count(_ == testClass) shouldBe (if (runCount > 0) 0 else 1)
          }
        }

        withClue("the outcomes of the runs that did not complete: ") {
          runs.flatMap(_.outcome).filter(_ != "stopped") shouldBe empty
        }
      }
    }
  }
}
