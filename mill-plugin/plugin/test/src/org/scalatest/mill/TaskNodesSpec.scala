package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TaskNodesSpec extends AnyWordSpec with should.Matchers {

  private val appTest: ModuleName = ModuleName("app.test")

  private val libTest: ModuleName = ModuleName("lib.test")

  /** Tasks labelled by their names; a task missing from `inputs` does not have any. */
  private def taskNodes(ownTasks: Map[ModuleName, Seq[String]], inputs: Map[String, Seq[String]] = Map.empty): TaskNodes[String] =
    new TaskNodes(ownTasks, inputs.getOrElse(_, Nil), TaskLabel(_))

  "Task nodes" when {
    "a task is one of a selected module's own tasks" should {
      "map it to that module" in {
        taskNodes(Map(appTest -> Seq("check of app.test"))).of(Some(TaskLabel("check of app.test"))) shouldBe OutputNode.Module(appTest)
      }
    }

    "one module's own tasks reach a task by two paths" should {
      "map it to that module" in {
        val nodes = taskNodes(
          Map(appTest -> Seq("check of app.test", "test inputs of app.test")),
          Map("check of app.test" -> Seq("app.resolvedMvnDeps"), "test inputs of app.test" -> Seq("app.compile"), "app.compile" -> Seq("app.resolvedMvnDeps"))
        )
        nodes.of(Some(TaskLabel("app.resolvedMvnDeps"))) shouldBe OutputNode.Module(appTest)
      }
    }

    "no selected module's own tasks reach a task" should {
      "not hold its label" in {
        taskNodes(Map(appTest -> Seq("check of app.test"))).holds(TaskLabel("lib.compile")) shouldBe false
      }
      "map its label to the root" in {
        taskNodes(Map(appTest -> Seq("check of app.test"))).of(Some(TaskLabel("lib.compile"))) shouldBe OutputNode.Root
      }
    }

    "given no label" should {
      "map it to the root" in {
        taskNodes(Map(appTest -> Seq("check of app.test"))).of(None) shouldBe OutputNode.Root
      }
    }

    "two selected modules' own tasks reach a task" should {
      "hold its label" in {
        val nodes = taskNodes(
          Map(appTest -> Seq("test inputs of app.test"), libTest -> Seq("test inputs of lib.test")),
          Map("test inputs of app.test" -> Seq("core.compile"), "test inputs of lib.test" -> Seq("core.compile"))
        )
        nodes.holds(TaskLabel("core.compile")) shouldBe true
      }
    }

    "copied with each module's run task" should {
      val ownTasks = Map(appTest -> Seq("test inputs of app.test"))
      val runTasks = Map(appTest -> "run of app.test")

      "leave the original without the run task" in {
        val original = taskNodes(ownTasks)
        original.withRunTasks(runTasks)
        original.holds(TaskLabel("run of app.test")) shouldBe false
      }
      "keep the node of each of the module's own tasks" in {
        taskNodes(ownTasks).withRunTasks(runTasks).of(Some(TaskLabel("test inputs of app.test"))) shouldBe OutputNode.Module(appTest)
      }
    }
  }
}
