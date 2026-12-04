package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.TaskOutputWorld.writtenLineOf
import org.scalatest.wordspec.AnyWordSpec

final class TaskOutputCaptureSpec extends AnyWordSpec with should.Matchers {

  private val appTestName: ModuleName = ModuleName("app.test")

  private val appTest: OutputNode = OutputNode.Module(appTestName)

  private val checkKey: PromptKey = PromptKey(Seq("1", "2"))

  private val compileKey: PromptKey = PromptKey(Seq("1", "3"))

  private def worldRunningOnAppTest(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    world.addJvmTestModules(Seq("app.test"))
    world.runTestCommandOn(Seq("app.test"))
    world
  }

  private def worldWithAnOpenConsolidation(): TaskOutputWorld = {
    val world = worldRunningOnAppTest()
    world.startConsolidation()
    world
  }

  private def refusesToEndTheConsolidationWithoutRunningTheEndAction(world: TaskOutputWorld): Unit = {
    var ended = false
    an[IllegalStateException] should be thrownBy world.capture.endConsolidation { ended = true }
    ended shouldBe false
  }

  "A task output capture" when {
    "a nested task writes before the consolidation starts" should {
      "show none of its lines on the console" in {
        val world = worldRunningOnAppTest()
        world.nestedTaskWrites(appTest, "resolving app.test")
        world.console.written shouldBe empty
      }
      "capture the held lines in arrival order once the consolidation starts, then each later line as it arrives" in {
        val world = worldRunningOnAppTest()
        world.nestedTaskWrites(appTest, "first")
        world.nestedTaskWrites(appTest, "second", LineStream.Stderr)
        world.startConsolidation()
        world.nestedTaskWrites(appTest, "third")
        world.endTestCommand().capturedLinesOf(appTestName) shouldBe Seq(CapturedLine.Stdout("first\n"), CapturedLine.Stderr("second\n"), CapturedLine.Stdout("third\n"))
      }
      "capture a held line against the root when its node is the root" in {
        val world = worldRunningOnAppTest()
        world.nestedTaskWrites(OutputNode.Root, "resolving core")
        world.startConsolidation()
        world.endTestCommand().capturedLines shouldBe Seq(CapturedLine.Stdout("resolving core\n"))
      }
    }

    "the test command writes before the consolidation starts" should {
      "show the line on the console at once" in {
        val world = worldRunningOnAppTest()
        world.testCommandWrites("resolving modules")
        world.console.written shouldBe Seq((LineOrigin.TestCommandStreams, writtenLineOf("resolving modules", LineStream.Stdout)))
      }
      "not capture the line once the consolidation starts" in {
        val world = worldRunningOnAppTest()
        world.testCommandWrites("resolving modules")
        world.startConsolidation()
        world.endTestCommand().capturedLines shouldBe empty
      }
    }

    "the consolidation has not started" should {
      "refuse to end the consolidation, without running the end action" in {
        refusesToEndTheConsolidationWithoutRunningTheEndAction(worldRunningOnAppTest())
      }
    }

    "the consolidation is open" should {
      "capture a nested task's line against the root when its node is the root" in {
        val world = worldWithAnOpenConsolidation()
        world.nestedTaskWrites(OutputNode.Root, "[warn] deprecated API", LineStream.Stderr)
        world.endTestCommand().capturedLines shouldBe Seq(CapturedLine.Stderr("[warn] deprecated API\n"))
      }
      "capture the test command's own line against the root, and not show it on the console" in {
        val world = worldWithAnOpenConsolidation()
        world.testCommandWrites("starting 2 test workers")
        world.console.written shouldBe empty
        world.endTestCommand().capturedLines shouldBe Seq(CapturedLine.Stdout("starting 2 test workers\n"))
      }
    }

    "the test command stops before the consolidation starts" should {
      "show each held line on the console in arrival order, with its origin and stream" in {
        val world = worldRunningOnAppTest()
        world.nestedTaskWrites(appTest, "resolving app.test", LineStream.Stdout, checkKey)
        world.nestedTaskWrites(OutputNode.Root, "[warn] deprecated API", LineStream.Stderr, compileKey)
        world.stopBeforeTheConsolidationStarts()
        world.console.written shouldBe Seq(
          (LineOrigin.NestedTask(checkKey), writtenLineOf("resolving app.test", LineStream.Stdout)),
          (LineOrigin.NestedTask(compileKey), writtenLineOf("[warn] deprecated API", LineStream.Stderr))
        )
      }
      "show a nested task's later line on the console" in {
        val world = worldRunningOnAppTest()
        world.stopBeforeTheConsolidationStarts()
        world.nestedTaskWrites(appTest, "resolving app.test", LineStream.Stderr, checkKey)
        world.console.written shouldBe Seq((LineOrigin.NestedTask(checkKey), writtenLineOf("resolving app.test", LineStream.Stderr)))
      }
      "refuse to be told afterwards that the consolidation started" in {
        val world = worldRunningOnAppTest()
        world.stopBeforeTheConsolidationStarts()
        an[IllegalStateException] should be thrownBy world.startConsolidation()
      }
      "refuse to end the consolidation, without running the end action" in {
        val world = worldRunningOnAppTest()
        world.stopBeforeTheConsolidationStarts()
        refusesToEndTheConsolidationWithoutRunningTheEndAction(world)
      }
    }

    "the consolidation has ended" should {
      "show a nested task's line on the console, with its origin and stream" in {
        val world = worldWithAnOpenConsolidation()
        world.endConsolidation()
        world.nestedTaskWrites(appTest, "[warn] unused import", LineStream.Stderr, compileKey)
        world.console.written shouldBe Seq((LineOrigin.NestedTask(compileKey), writtenLineOf("[warn] unused import", LineStream.Stderr)))
      }
    }

    "a line is written while the consolidation ends" should {
      "show a line that the ending thread writes on the console, and not capture it" in {
        val world = worldWithAnOpenConsolidation()
        world.endConsolidation(whileEnding = world.nestedTaskWrites(appTest, "closing 2 test workers"))
        world.console.lines shouldBe Seq("closing 2 test workers")
        world.consolidatedOutput.capturedLinesOf(appTestName) shouldBe empty
      }
      "show a line that another thread writes on the console, without that thread throwing" in {
        val world = worldWithAnOpenConsolidation()
        @volatile var thrown: Option[Throwable] = None
        var writer: Option[Thread] = None
        world.endConsolidation(whileEnding = {
          val thread = TestThreads.start("late task") {
            try {
              world.nestedTaskWrites(appTest, "compiled 3 sources")
            } catch {
              case throwable: Throwable => thrown = Some(throwable)
            }
          }
          writer = Some(thread)
          TestThreads.awaitCondition(thread.getState == Thread.State.BLOCKED) shouldBe true
        })
        writer.foreach(_.join(TestThreads.timeout.toMillis))
        thrown shouldBe None
        world.console.lines shouldBe Seq("compiled 3 sources")
        world.consolidatedOutput.capturedLinesOf(appTestName) shouldBe empty
      }
    }
  }
}
