package org.scalatest.mill

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class EvaluatedTasksSpec extends AnyWordSpec with should.Matchers {

  import EvaluatedTasksSpec.*

  "A task's value or failure" when {
    "the task succeeded" should {
      "be its value" in {
        val tasks = evaluated(Map("core.compile" -> TaskOutcome.Succeeded(42)))
        tasks.valueOrFailure("core.compile") shouldBe Right(42)
      }
    }

    "the task failed" should {
      "name the task with its own failure" in {
        val tasks = evaluated(Map("core.compile" -> TaskOutcome.Failed("Compilation failed")))
        tasks.valueOrFailure("core.compile") shouldBe Left("core.compile Compilation failed")
      }
    }

    "a task upstream of the task failed" should {
      "name the upstream task with its failure" in {
        val tasks = evaluated(
          Map("core.compile" -> TaskOutcome.Failed("Compilation failed")),
          inputs = lookup(Map("core.test.compile" -> Seq("core.compile")))
        )
        tasks.valueOrFailure("core.test.compile") shouldBe Left("core.compile Compilation failed")
      }
    }

    "a failed upstream task is reached by two paths" should {
      val twoPaths = Map(
        "core.test.compile" -> Seq("core.compile", "core.resources"),
        "core.compile" -> Seq("core.sources"),
        "core.resources" -> Seq("core.sources")
      )

      "name the upstream task once" in {
        val tasks = evaluated(Map("core.sources" -> TaskOutcome.Failed("sources fails")), inputs = lookup(twoPaths))
        tasks.valueOrFailure("core.test.compile") shouldBe Left("core.sources sources fails")
      }

      "visit the upstream task once" in {
        val inputs = new RecordingInputs(twoPaths)
        evaluated(Map("core.sources" -> TaskOutcome.Failed("sources fails")), inputs.of).valueOrFailure("core.test.compile")
        inputs.callsFor("core.sources") shouldBe 1
      }
    }

    "a failed task has no name" should {
      "give its failure without a name" in {
        val tasks = evaluated(
          Map("resolution" -> TaskOutcome.Failed("Resolution failed")),
          inputs = lookup(Map("core.test.compile" -> Seq("resolution"))),
          unnamed = Set("resolution")
        )
        tasks.valueOrFailure("core.test.compile") shouldBe Left("Resolution failed")
      }
    }
  }
}

private object EvaluatedTasksSpec {

  /** Tasks keyed by their names, except those in `unnamed`, which have none. */
  def evaluated(
      outcomes: Map[String, TaskOutcome],
      inputs: String => Seq[String] = lookup(Map.empty),
      unnamed: Set[String] = Set.empty
  ): EvaluatedTasks[String] =
    new EvaluatedTasks(outcomes, inputs, task => Option.when(!unnamed.contains(task))(TaskName(task)))

  /** Each task's inputs, looked up in `inputs`; a task not in it has none. */
  def lookup(inputs: Map[String, Seq[String]]): String => Seq[String] = inputs.getOrElse(_, Nil)

  /** Each task's inputs, recording every task they are asked for. */
  final class RecordingInputs(inputs: Map[String, Seq[String]]) {

    private val calls = mutable.ListBuffer.empty[String]

    def of(task: String): Seq[String] = {
      calls += task
      inputs.getOrElse(task, Nil)
    }

    def callsFor(task: String): Int = calls.count(_ == task)
  }
}
