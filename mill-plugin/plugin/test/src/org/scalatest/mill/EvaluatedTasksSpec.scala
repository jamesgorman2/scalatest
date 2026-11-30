package org.scalatest.mill

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class EvaluatedTasksSpec extends AnyWordSpec with should.Matchers {

  "A task's value or failure" when {
    "the task succeeded" should {
      "be its value" in {
        val tasks = EvaluatedTasksSpec.evaluated(Map("core.compile" -> TaskOutcome.Succeeded(42)))
        tasks.valueOrFailure("core.compile") shouldBe Right(42)
      }
    }

    "the task failed" should {
      "name the task with its own failure" in {
        val tasks = EvaluatedTasksSpec.evaluated(Map("core.compile" -> TaskOutcome.Failed("Compilation failed")))
        tasks.valueOrFailure("core.compile") shouldBe Left("core.compile Compilation failed")
      }
    }

    "a task upstream of the task failed" should {
      "name the upstream task with its failure" in {
        val tasks = EvaluatedTasksSpec.evaluated(
          Map("core.compile" -> TaskOutcome.Failed("Compilation failed")),
          inputs = Map("core.test.compile" -> Seq("core.compile"))
        )
        tasks.valueOrFailure("core.test.compile") shouldBe Left("core.compile Compilation failed")
      }
    }

    "a failed upstream task is reached by two paths" should {
      "name the upstream task once" in {
        val tasks = EvaluatedTasksSpec.evaluated(
          Map("core.sources" -> TaskOutcome.Failed("sources fails")),
          inputs = Map(
            "core.test.compile" -> Seq("core.compile", "core.resources"),
            "core.compile" -> Seq("core.sources"),
            "core.resources" -> Seq("core.sources")
          )
        )
        tasks.valueOrFailure("core.test.compile") shouldBe Left("core.sources sources fails")
      }
    }

    "a failed task has no name" should {
      "give its failure without a name" in {
        val tasks = EvaluatedTasksSpec.evaluated(
          Map("resolution" -> TaskOutcome.Failed("Resolution failed")),
          inputs = Map("core.test.compile" -> Seq("resolution")),
          unnamed = Set("resolution")
        )
        tasks.valueOrFailure("core.test.compile") shouldBe Left("Resolution failed")
      }
    }
  }
}

private object EvaluatedTasksSpec {

  /** Tasks keyed by their names, except those in `unnamed`, which have none. */
  def evaluated(outcomes: Map[String, TaskOutcome], inputs: Map[String, Seq[String]] = Map.empty, unnamed: Set[String] = Set.empty): EvaluatedTasks[String] =
    new EvaluatedTasks(outcomes, task => inputs.getOrElse(task, Nil), task => Option.when(!unnamed.contains(task))(TaskName(task)))
}
