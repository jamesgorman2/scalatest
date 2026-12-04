package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.TaskOutputWorld.compileOf
import org.scalatest.mill.TaskOutputWorld.taskWriteOf
import org.scalatest.wordspec.AnyWordSpec

final class NestedTaskLinesSpec extends AnyWordSpec with should.Matchers {

  private val appTest: ModuleName = ModuleName("app.test")

  private val red: String = "\u001b[31m"

  private def worldRunningOnAppTestAndLibTest(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    world.addJvmTestModules(Seq("app.test", "lib.test"))
    world.runTestCommandOn(Seq("app.test", "lib.test"))
    world
  }

  private def key(parts: String*): PromptKey = PromptKey(parts)

  private def writesTheLine(evaluation: NestedTaskLines, key: PromptKey, line: String): Unit =
    evaluation.taskWrote(key, taskWriteOf(Seq(line), LineStream.Stderr))

  private def neitherShownNorCaptured(world: TaskOutputWorld): Unit = {
    world.stopBeforeTheConsolidationStarts()
    world.console.written shouldBe empty
  }

  "A nested evaluation's task lines" when {
    "a write's key starts with several recorded keys" should {
      "capture the write against the node of the longest one whose label is a task's" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runEvaluation.promptLineSet(key("1"), compileOf("lib.test"))
        world.runEvaluation.promptLineSet(key("1", "3"), compileOf("app.test"))
        world.runEvaluation.promptLineSet(key("1", "3", "zinc"), "zinc")
        writesTheLine(world.runEvaluation, key("1", "3", "zinc"), "compiling 3 Scala sources")
        world.endTestCommandAndReadLinesCapturedAgainst("app.test") shouldBe Seq("compiling 3 Scala sources")
      }
    }

    "a write's key shares only the first characters of a recorded key's last part" should {
      "capture the write against the root" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runEvaluation.promptLineSet(key("1", "1"), compileOf("app.test"))
        writesTheLine(world.runEvaluation, key("1", "12"), "compiling 3 Scala sources")
        world.endTestCommand().capturedLines.map(TaskOutputWorld.textOf) shouldBe Seq("compiling 3 Scala sources")
      }
    }

    "a key's label is recorded again" should {
      "capture a later write against the node of the latest label" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runEvaluation.promptLineSet(key("1", "1"), compileOf("lib.test"))
        world.runEvaluation.promptLineSet(key("1", "1"), compileOf("app.test"))
        writesTheLine(world.runEvaluation, key("1", "1"), "compiling 3 Scala sources")
        world.endTestCommandAndReadLinesCapturedAgainst("app.test") shouldBe Seq("compiling 3 Scala sources")
      }
    }

    "a task of the check fails" should {
      "drop Mill's line reporting it, whatever its colour" in {
        val world = worldRunningOnAppTestAndLibTest()
        val check = TaskOutputWorld.checkOf("app.test")
        world.checkEvaluation.promptLineSet(key("1", "1"), check)
        writesTheLine(world.checkEvaluation, key("1", "1"), s"[${ red }error${ TaskOutputWorld.reset }] $check task failed")
        neitherShownNorCaptured(world)
      }
    }

    "Mill's line reporting a failed task has no colour and ends in a carriage return and a line end" should {
      "drop it" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runEvaluation.promptLineSet(key("1", "1"), compileOf("app.test"))
        writesTheLine(world.runEvaluation, key("1", "1"), s"[error] ${ compileOf("app.test") } task failed\r")
        neitherShownNorCaptured(world)
      }
    }

    "a write of several lines starts with the text of Mill's line reporting that its task failed" should {
      "capture every line" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runEvaluation.promptLineSet(key("1", "1"), compileOf("app.test"))
        world.runEvaluation.taskWrote(key("1", "1"), taskWriteOf(Seq(s"[error] ${ compileOf("app.test") } task failed", "[error] one error found"), LineStream.Stderr))
        world.endTestCommand().capturedLinesOf(appTest) shouldBe Seq(
          CapturedLine.Stderr(s"[error] ${ compileOf("app.test") } task failed\n"),
          CapturedLine.Stderr("[error] one error found\n")
        )
      }
    }

    "a line reports that a task other than the writing task failed" should {
      "capture it" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runEvaluation.promptLineSet(key("1", "1"), compileOf("app.test"))
        writesTheLine(world.runEvaluation, key("1", "1"), s"[error] ${ compileOf("lib.test") } task failed")
        world.endTestCommandAndReadLinesCapturedAgainst("app.test") shouldBe Seq(s"[error] ${ compileOf("lib.test") } task failed")
      }
    }
  }
}
