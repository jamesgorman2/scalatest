package org.scalatest.mill.output.tasks

import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.wordspec.AnyWordSpec

final class TaskOutputNodesSpec extends AnyWordSpec with should.Matchers {

  private enum CapturedAgainst {
    case Root
    case Module(name: ModuleName)
  }

  private val appTest: ModuleName = ModuleName("app.test")

  private val libTest: ModuleName = ModuleName("lib.test")

  /**
   * The nodes that a line of the task with the first of `labels` that has a node is captured against. A task missing
   * from `inputs` does not have any. Each of `endedModules` ends before the line is written.
   */
  private def nodesTakingALineOf(labels: String*)(
      tasks: Map[ModuleName, Seq[String]],
      inputs: Map[String, Seq[String]] = Map.empty,
      endedModules: Seq[ModuleName] = Nil
  ): Seq[CapturedAgainst] = {
    val consolidation = SelectedModulesConsolidation.start(tasks.keys.toSeq)
    val line = CapturedIO.Stderr("[warn] unused import\n")
    val node = TaskOutputNodes.from(consolidation, tasks, inputs.getOrElse(_, Nil)).of(labels.map(TaskLabel(_)))
    endedModules.foreach(consolidation.module(_).end())
    node.add(line)
    val state = consolidation.state
    state.attachments.output.map(_ => CapturedAgainst.Root) ++
      state.modules.flatMap(module => module.attachments.output.map(_ => CapturedAgainst.Module(module.name)))
  }

  "Task output nodes" when {
    "a task is one of a module's own tasks" should {
      "give that module's node" in {
        nodesTakingALineOf("check of app.test")(Map(appTest -> Seq("check of app.test"))) shouldBe Seq(CapturedAgainst.Module(appTest))
      }
    }

    "a task is one of a module's own tasks, and the module has ended" should {
      "give a node that adds the task's line to the root" in {
        nodesTakingALineOf("app.test.compile")(Map(appTest -> Seq("app.test.compile")), endedModules = Seq(appTest)) shouldBe Seq(CapturedAgainst.Root)
      }
    }

    "one module's own tasks reach a task by two paths" should {
      "give that module's node" in {
        nodesTakingALineOf("app.resolvedMvnDeps")(
          Map(appTest -> Seq("check of app.test", "test inputs of app.test")),
          Map("check of app.test" -> Seq("app.resolvedMvnDeps"), "test inputs of app.test" -> Seq("app.compile"), "app.compile" -> Seq("app.resolvedMvnDeps"))
        ) shouldBe Seq(CapturedAgainst.Module(appTest))
      }
    }

    "no module's own tasks reach a task" should {
      "give the root" in {
        nodesTakingALineOf("lib.compile")(Map(appTest -> Seq("check of app.test"))) shouldBe Seq(CapturedAgainst.Root)
      }
      "give the node of the next label that has one" in {
        nodesTakingALineOf("zinc", "check of app.test")(Map(appTest -> Seq("check of app.test"))) shouldBe Seq(CapturedAgainst.Module(appTest))
      }
    }

    "given no label" should {
      "give the root" in {
        nodesTakingALineOf()(Map(appTest -> Seq("check of app.test"))) shouldBe Seq(CapturedAgainst.Root)
      }
    }

    "two modules' own tasks reach a task" should {
      "give the root, though the next label has a module's node" in {
        nodesTakingALineOf("core.compile", "test inputs of app.test")(
          Map(appTest -> Seq("test inputs of app.test"), libTest -> Seq("test inputs of lib.test")),
          Map("test inputs of app.test" -> Seq("core.compile"), "test inputs of lib.test" -> Seq("core.compile"))
        ) shouldBe Seq(CapturedAgainst.Root)
      }
    }
  }
}
