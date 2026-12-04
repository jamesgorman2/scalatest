package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.InMemoryTask.Check
import org.scalatest.mill.InMemoryTask.Compile
import org.scalatest.mill.TaskOutputWorld.taskFailedLineOf
import org.scalatest.mill.TaskOutputWorld.taskWriteOf

final class NestedTaskLinesSpec extends AnyFreeSpec with should.Matchers {

  private val appTest: ModuleName = ModuleName("app.test")

  private val libTest: ModuleName = ModuleName("lib.test")

  private val appTestCompile: TaskLabel = Compile(appTest).label

  private val libTestCompile: TaskLabel = Compile(libTest).label

  private val red: String = "\u001b[31m"

  private def worldRunningOnAppTestAndLibTest(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    world.addJvmTestModules(Seq("app.test", "lib.test"))
    world.runTestCommandOn(Seq("app.test", "lib.test"))
    world
  }

  private def key(parts: String*): PromptKey = PromptKey(parts)

  private def writesTheLine(taskLines: NestedTaskLines, key: PromptKey, line: String): Unit =
    taskLines.taskWrote(key, taskWriteOf(Seq(line), LineStream.Stderr))

  private def neitherShownNorCaptured(world: TaskOutputWorld): Unit = {
    world.stopBeforeTheConsolidationStarts()
    world.console.written shouldBe empty
  }

  "A nested evaluation's task lines" - {
    "where a write's key starts with several recorded keys" - {
      "capture the write against the node of the longest one whose label is a task's" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runTaskLines.promptLineSet(key("1"), libTestCompile)
        world.runTaskLines.promptLineSet(key("1", "3"), appTestCompile)
        world.runTaskLines.promptLineSet(key("1", "3", "zinc"), TaskLabel("zinc"))
        writesTheLine(world.runTaskLines, key("1", "3", "zinc"), "compiling 3 Scala sources")
        world.endTestCommandAndReadLinesCapturedAgainst("app.test") shouldBe Seq("compiling 3 Scala sources")
      }
    }

    "where a write's key, such as `1-12`, starts with the text of a recorded key, such as `1-1`, but not with its parts" - {
      "capture the write against the root" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runTaskLines.promptLineSet(key("1", "1"), appTestCompile)
        writesTheLine(world.runTaskLines, key("1", "12"), "compiling 3 Scala sources")
        world.endTestCommandAndReadLinesCapturedAgainstTheRoot() shouldBe Seq("compiling 3 Scala sources")
      }
    }

    "where a key's label is recorded again" - {
      "capture a later write against the node of the latest label" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runTaskLines.promptLineSet(key("1", "1"), libTestCompile)
        world.runTaskLines.promptLineSet(key("1", "1"), appTestCompile)
        writesTheLine(world.runTaskLines, key("1", "1"), "compiling 3 Scala sources")
        world.endTestCommandAndReadLinesCapturedAgainst("app.test") shouldBe Seq("compiling 3 Scala sources")
      }
    }

    "where a task of the check fails" - {
      "drop Mill's line reporting it, whatever its colour" in {
        val world = worldRunningOnAppTestAndLibTest()
        val check = Check(appTest).label
        world.checkTaskLines.promptLineSet(key("1", "1"), check)
        writesTheLine(world.checkTaskLines, key("1", "1"), s"[${ red }error${ TaskOutputWorld.reset }] ${ check.value } task failed")
        neitherShownNorCaptured(world)
      }
    }

    "where Mill's uncoloured line reporting a failed task ends in `\\r\\n`" - {
      "drop it" in {
        val world = worldRunningOnAppTestAndLibTest()
        world.runTaskLines.promptLineSet(key("1", "1"), appTestCompile)
        writesTheLine(world.runTaskLines, key("1", "1"), s"${ taskFailedLineOf(appTestCompile) }\r")
        neitherShownNorCaptured(world)
      }
    }

    "where a write of several lines starts with the text of Mill's line reporting that its task failed" - {
      "capture every line" in {
        val world = worldRunningOnAppTestAndLibTest()
        val failedLine = taskFailedLineOf(appTestCompile)
        world.runTaskLines.promptLineSet(key("1", "1"), appTestCompile)
        world.runTaskLines.taskWrote(key("1", "1"), taskWriteOf(Seq(failedLine, "[error] one error found"), LineStream.Stderr))
        world.endTestCommand().capturedLinesOf(appTest) shouldBe Seq(CapturedLine.Stderr(s"$failedLine\n"), CapturedLine.Stderr("[error] one error found\n"))
      }
    }

    "where Mill's line reporting that a task failed is written under a longer key than the task's" - {
      "capture it" in {
        val world = worldRunningOnAppTestAndLibTest()
        val failedLine = taskFailedLineOf(appTestCompile)
        world.runTaskLines.promptLineSet(key("1", "1"), appTestCompile)
        writesTheLine(world.runTaskLines, key("1", "1", "zinc"), failedLine)
        world.endTestCommandAndReadLinesCapturedAgainst("app.test") shouldBe Seq(failedLine)
      }
    }

    "where a line reports that a task other than the writing task failed" - {
      "capture it" in {
        val world = worldRunningOnAppTestAndLibTest()
        val otherTaskFailed = taskFailedLineOf(libTestCompile)
        world.runTaskLines.promptLineSet(key("1", "1"), appTestCompile)
        writesTheLine(world.runTaskLines, key("1", "1"), otherTaskFailed)
        world.endTestCommandAndReadLinesCapturedAgainst("app.test") shouldBe Seq(otherTaskFailed)
      }
    }
  }
}
