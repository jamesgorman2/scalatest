package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TaskNodesSpec extends AnyWordSpec with should.Matchers {

  private val appTest: ModuleName = ModuleName("app.test")

  private val libTest: ModuleName = ModuleName("lib.test")

  /** Tasks labelled by their names; a task missing from `inputs` has none. */
  private def taskNodes(goalTasks: Map[ModuleName, Seq[String]], inputs: Map[String, Seq[String]] = Map.empty): TaskNodes[String] =
    new TaskNodes(goalTasks, inputs.getOrElse(_, Nil), identity)

  "Task nodes" when {
    "a task is one of a selected module's goal tasks" should {
      "map it to that module" in {
        taskNodes(Map(appTest -> Seq("check of app.test"))).nodeOf("check of app.test") shouldBe OutputNode.Module(appTest)
      }
    }

    "one module's goal tasks reach a task by two paths" should {
      "map it to that module" in {
        val nodes = taskNodes(
          Map(appTest -> Seq("check of app.test", "test inputs of app.test")),
          Map("check of app.test" -> Seq("app.resolvedMvnDeps"), "test inputs of app.test" -> Seq("app.compile"), "app.compile" -> Seq("app.resolvedMvnDeps"))
        )
        nodes.nodeOf("app.resolvedMvnDeps") shouldBe OutputNode.Module(appTest)
      }
    }

    "no selected module's goal tasks reach a task" should {
      "not hold its label" in {
        taskNodes(Map(appTest -> Seq("check of app.test"))).holds("lib.compile") shouldBe false
      }
      "map its label to the root" in {
        taskNodes(Map(appTest -> Seq("check of app.test"))).nodeOf("lib.compile") shouldBe OutputNode.Root
      }
    }

    "two selected modules' goal tasks reach a task" should {
      "hold its label" in {
        val nodes = taskNodes(
          Map(appTest -> Seq("test inputs of app.test"), libTest -> Seq("test inputs of lib.test")),
          Map("test inputs of app.test" -> Seq("core.compile"), "test inputs of lib.test" -> Seq("core.compile"))
        )
        nodes.holds("core.compile") shouldBe true
      }
    }

    "copied with each module's run task" should {
      val goalTasks = Map(appTest -> Seq("test inputs of app.test"))
      val runTasks = Map(appTest -> "run of app.test")

      "leave the original without the run task" in {
        val original = taskNodes(goalTasks)
        original.withRunTasks(runTasks)
        original.holds("run of app.test") shouldBe false
      }
      "keep each goal task's node" in {
        taskNodes(goalTasks).withRunTasks(runTasks).nodeOf("test inputs of app.test") shouldBe OutputNode.Module(appTest)
      }
    }
  }
}
