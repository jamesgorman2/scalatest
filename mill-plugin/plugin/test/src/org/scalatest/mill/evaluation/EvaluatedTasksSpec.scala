package org.scalatest.mill.evaluation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class EvaluatedTasksSpec extends AnyWordSpec with should.Matchers {

  import EvaluatedTasksSpec.*

  "A task's result" when {
    "the task succeeded" should {
      "be its value" in {
        val tasks = evaluated(Map("core.compile" -> TaskOutcome.Succeeded(42)))
        tasks.resultOf("core.compile") shouldBe TaskResult.Succeeded(42)
      }
    }

    "the task failed" should {
      "name the task with its own failure" in {
        val tasks = evaluated(Map("core.compile" -> TaskOutcome.Failed("Compilation failed")))
        tasks.resultOf("core.compile") shouldBe TaskResult.Failed("core.compile Compilation failed")
      }
    }

    "a task upstream of the task failed" should {
      "name the upstream task with its failure" in {
        val tasks = evaluated(
          Map("core.compile" -> TaskOutcome.Failed("Compilation failed")),
          inputs = lookup(Map("core.test.compile" -> Seq("core.compile")))
        )
        tasks.resultOf("core.test.compile") shouldBe TaskResult.Failed("core.compile Compilation failed")
      }
    }

    "a failed task has no name" should {
      "give its failure without a name" in {
        val tasks = evaluated(
          Map("resolution" -> TaskOutcome.Failed("Resolution failed")),
          inputs = lookup(Map("core.test.compile" -> Seq("resolution"))),
          unnamed = Set("resolution")
        )
        tasks.resultOf("core.test.compile") shouldBe TaskResult.Failed("Resolution failed")
      }
    }

    "the task was skipped, and neither it nor any task upstream of it failed" should {
      "say the task did not run" in {
        val tasks = evaluated(
          Map("core.compile" -> TaskOutcome.Succeeded(42)),
          inputs = lookup(Map("core.test.compile" -> Seq("core.compile")))
        )
        tasks.resultOf("core.test.compile") shouldBe TaskResult.NotRun
      }
    }
  }
}

private object EvaluatedTasksSpec {

  /** Tasks keyed by their names, except those in `unnamed`, which do not have one. */
  def evaluated(
      outcomes: Map[String, TaskOutcome],
      inputs: String => Seq[String] = lookup(Map.empty),
      unnamed: Set[String] = Set.empty
  ): EvaluatedTasks[String] =
    new EvaluatedTasks(outcomes, inputs, task => Option.when(!unnamed.contains(task))(TaskName(task)))

  /** Each task's inputs, looked up in `inputs`; a task not in it does not have any. */
  def lookup(inputs: Map[String, Seq[String]]): String => Seq[String] = inputs.getOrElse(_, Nil)
}
