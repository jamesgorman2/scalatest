package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should
import org.scalatest.mill.TaskOutputWorld.taskWriteOf
import org.scalatest.wordspec.AnyWordSpec

final class TaskOutputCaptureSpec extends AnyWordSpec with should.Matchers {

  private val appTestName: ModuleName = ModuleName("app.test")

  private val appTest: OutputNode = OutputNode.Module(appTestName)

  private val checkKey: PromptKey = PromptKey(Seq("1", "2"))

  private val compileKey: PromptKey = PromptKey(Seq("1", "3"))

  private def worldRunningOnAppTest(): TaskOutputWorld = {
    val world = new TaskOutputWorld
    world.addJvmTestModules(Seq("app.test"))
    world.startScalatestTestOn(Seq("app.test"))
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
      "capture held writes line by line in arrival order once the consolidation starts, then each later write as it arrives" in {
        val world = worldRunningOnAppTest()
        world.nestedTaskWritesInOneWrite(appTest, Seq("first", "second"))
        world.nestedTaskWrites(appTest, "third", LineStream.Stderr)
        world.startConsolidation()
        world.nestedTaskWritesInOneWrite(appTest, Seq("fourth", "fifth"))
        world.endScalatestTest().capturedLinesOf(appTestName) shouldBe Seq(
          CapturedLine.Stdout("first\n"),
          CapturedLine.Stdout("second\n"),
          CapturedLine.Stderr("third\n"),
          CapturedLine.Stdout("fourth\n"),
          CapturedLine.Stdout("fifth\n")
        )
      }
      "capture a held line against the root when its node is the root" in {
        val world = worldRunningOnAppTest()
        world.nestedTaskWrites(OutputNode.Root, "resolving core")
        world.startConsolidation()
        world.endScalatestTest().capturedLines shouldBe Seq(CapturedLine.Stdout("resolving core\n"))
      }
    }

    "scalatest/test writes before the consolidation starts" should {
      "show the line on the console at once" in {
        val world = worldRunningOnAppTest()
        world.scalatestTestWrites("resolving modules")
        world.console.written shouldBe Seq((WriteOrigin.TestCommandStreams, taskWriteOf(Seq("resolving modules"), LineStream.Stdout)))
      }
      "not capture the line once the consolidation starts" in {
        val world = worldRunningOnAppTest()
        world.scalatestTestWrites("resolving modules")
        world.startConsolidation()
        world.endScalatestTest().capturedLines shouldBe empty
      }
    }

    "the consolidation has not started" should {
      "refuse to end the consolidation, without running the end action" in {
        refusesToEndTheConsolidationWithoutRunningTheEndAction(worldRunningOnAppTest())
      }
      "refuse to be told that scalatest/test stopped with the consolidation open" in {
        an[IllegalStateException] should be thrownBy worldRunningOnAppTest().capture.testCommandStoppedWithTheConsolidationOpen()
      }
    }

    "scalatest/test stops with the consolidation open" should {
      "show a nested task's later write on the console" in {
        val world = worldWithAnOpenConsolidation()
        world.capture.testCommandStoppedWithTheConsolidationOpen()
        world.nestedTaskWrites(appTest, "closing 2 test workers", LineStream.Stderr, compileKey)
        world.console.written shouldBe Seq((WriteOrigin.NestedTask(compileKey), taskWriteOf(Seq("closing 2 test workers"), LineStream.Stderr)))
      }
    }

    "the consolidation is open" should {
      "capture a nested task's line against the root when its node is the root" in {
        val world = worldWithAnOpenConsolidation()
        world.nestedTaskWrites(OutputNode.Root, "[warn] deprecated API", LineStream.Stderr)
        world.endScalatestTest().capturedLines shouldBe Seq(CapturedLine.Stderr("[warn] deprecated API\n"))
      }
      "not show scalatest/test's own line on the console" in {
        val world = worldWithAnOpenConsolidation()
        world.scalatestTestWrites("starting 2 test workers")
        world.console.written shouldBe empty
      }
    }

    "scalatest/test stops before the consolidation starts" should {
      "show each held write on the console once, whole, in arrival order, with its origin and stream" in {
        val world = worldRunningOnAppTest()
        world.nestedTaskWrites(appTest, "resolving app.test", LineStream.Stdout, checkKey)
        world.nestedTaskWritesInOneWrite(OutputNode.Root, Seq("[error] not found: value bar", "[error] one error found"), LineStream.Stderr, compileKey)
        world.stopBeforeTheConsolidationStarts()
        world.console.written shouldBe Seq(
          (WriteOrigin.NestedTask(checkKey), taskWriteOf(Seq("resolving app.test"), LineStream.Stdout)),
          (WriteOrigin.NestedTask(compileKey), taskWriteOf(Seq("[error] not found: value bar", "[error] one error found"), LineStream.Stderr))
        )
      }
      "show a nested task's later write on the console" in {
        val world = worldRunningOnAppTest()
        world.stopBeforeTheConsolidationStarts()
        world.nestedTaskWrites(appTest, "resolving app.test", LineStream.Stderr, checkKey)
        world.console.written shouldBe Seq((WriteOrigin.NestedTask(checkKey), taskWriteOf(Seq("resolving app.test"), LineStream.Stderr)))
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
      "show a nested task's write on the console once, whole, with its origin and stream" in {
        val world = worldWithAnOpenConsolidation()
        world.endConsolidation()
        world.nestedTaskWritesInOneWrite(appTest, Seq("[error] not found: value bar", "[error] one error found"), LineStream.Stderr, compileKey)
        world.console.written shouldBe Seq((WriteOrigin.NestedTask(compileKey), taskWriteOf(Seq("[error] not found: value bar", "[error] one error found"), LineStream.Stderr)))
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
