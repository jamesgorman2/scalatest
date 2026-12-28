package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Modules
import org.scalatest.mill.tags.Workers

@Modules
@Workers
final class HaltOnFailureAcrossWorkersSpec extends AnyFreeSpec with should.Matchers with ResultFixture {

  // Mill can run this many workers at once, so several workers can take classes from the same fork group's queue.
  private val jobs: Int = 3

  private val failingClass: String = "samples.FailingSuite"

  // After its first class, a worker takes classes in order of name. These classes come before the failing class, so a
  // worker has usually run another class before it takes the failing class. On Windows, a worker also takes its first class
  // in order of name, so there is one of these classes for each worker.
  private val earlySlowClasses: Seq[String] = (1 to jobs).map(number => s"samples.EarlySlowSuite$number")

  // At most five of the classes SlowSuite01 to SlowSuite06 start before the failure, so at least one is still waiting. Each
  // of the three workers can start one as its first class. After a worker takes the failing class, each of the other two
  // workers can start one more, which runs until the queue is empty.
  private val forkGroupWithFailingClass: Seq[String] = (earlySlowClasses :+ failingClass) ++ slowClasses(1 to 6)

  // The worker in which the test fails does not take classes from this fork group, so only `scalatest/test` can stop these
  // classes from running. At most three of the four start before the failure, one in each worker, because each one runs
  // until the queue is empty. At least one is therefore still waiting.
  private val otherForkGroup: Seq[String] = slowClasses(7 to 10)

  private def slowClasses(numbers: Range): Seq[String] = numbers.map(number => f"samples.SlowSuite$number%02d")

  private def testForkGrouping(forkGroups: Seq[String]*): String = {
    val groups = forkGroups.map(_.map(testClass => s"\"$testClass\"").mkString("Seq(", ", ", ")"))
    s"def testForkGrouping = Task { Seq(${groups.mkString(", ")}) }"
  }

  "scalatest/test --halt-on-failure" - {
    "stops the worker in which a test fails, and does not run the waiting test classes of any fork group" in {
      val (result, json) = sharedResultBuild.use { build =>
        build.addSuites("FailingSuite", "SlowSuites")
        build.addToTestModule("def testParallelism = true", testForkGrouping(forkGroupWithFailingClass, otherForkGroup))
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

        // On Windows, several workers can take the same class from Mill's queue.
        val runsOfFailingClass = runs.filter(_.contents.exists(_.className == failingClass))
        withClue("each run of the failing class: ") {
          runsOfFailingClass should not be empty
          runsOfFailingClass.foreach { run =>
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

        Seq(forkGroupWithFailingClass, otherForkGroup).foreach { testClasses =>
          withClue(s"the test classes that did not run, in the fork group ${testClasses.mkString(", ")}: ") {
            testClasses.intersect(testClassesNotRun) should not be empty
          }
        }

        (forkGroupWithFailingClass ++ otherForkGroup).foreach { testClass =>
          val runCount = runs.count(_.contents.exists(_.className == testClass))
          withClue(s"the number of times that $testClass, which is in $runCount runs, is shown as not run: ") {
            testClassesNotRun.count(_ == testClass) shouldBe (if (runCount > 0) 0 else 1)
          }
        }

        withClue("the outcomes of the runs, other than completed and stopped: ") {
          runs.flatMap(_.outcome).filter(_ != "stopped") shouldBe empty
        }
      }
    }
  }
}
