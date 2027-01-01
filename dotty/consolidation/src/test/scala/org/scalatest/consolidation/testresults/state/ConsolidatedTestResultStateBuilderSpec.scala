package org.scalatest.consolidation.testresults.state

import java.time.Instant
import java.util.concurrent.{ CountDownLatch, Executors, TimeUnit }
import scala.concurrent.{ Await, ExecutionContext, Future }
import scala.concurrent.duration.DurationInt
import scala.util.{ Success, Try }
import org.scalatest.consolidation.{ CapturedIO, ModuleName, ModuleSelector }
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidatedTestResultStateBuilderSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  /** A clock that, once armed, tells `ending` that it is being read, then waits for `mayEnd` before it gives the time. */
  private final class ClockHoldingAnEnd extends (() => Instant) {

    @volatile var armed: Boolean = false

    val ending: CountDownLatch = new CountDownLatch(1)

    val mayEnd: CountDownLatch = new CountDownLatch(1)

    def apply(): Instant = {
      if (armed) {
        ending.countDown()
        mayEnd.await(10, TimeUnit.SECONDS)
      }
      Instant.EPOCH
    }
  }

  private def startThread(body: => Unit): Thread = {
    val thread = new Thread(() => body)
    thread.setDaemon(true)
    thread.start()
    thread
  }

  /** The lines attached to `core`, then those attached to the root. */
  private def linesOf(consolidation: ConsolidatedTestResultStateBuilder): (Vector[CapturedIO], Vector[CapturedIO]) = {
    val state = consolidation.state
    (state.modules.filter(_.name == core).flatMap(_.attachments.output), state.attachments.output)
  }

  "A consolidation" when {
    "started" should {
      "read its start time from the clock" in {
        started(clockAt(1000L)).state.duration shouldBe TimeRange(at(1000L), None)
      }
      "hold its build tool" in {
        started().state.buildTool shouldBe buildTool
      }
      "not be complete" in {
        started().state.complete shouldBe false
      }
    }

    "given selectors, lines and failures" should {
      "hold its selectors in the order in which they were added" in {
        val consolidation = started()
        consolidation.add(ModuleSelector("core", Vector(core)))
        consolidation.add(ModuleSelector("__", Vector(api, core)))
        consolidation.state.selectors shouldBe Vector(ModuleSelector("core", Vector(core)), ModuleSelector("__", Vector(api, core)))
      }
      "attach lines and failures to the root in the order in which they were added" in {
        val consolidation = started()
        consolidation.add(stdout("compiling"))
        consolidation.addFailure("core.test did not compile")
        consolidation.add(CapturedIO.Stderr("done"))
        consolidation.state.attachments shouldBe Attachments(Vector("core.test did not compile"), Vector(stdout("compiling"), CapturedIO.Stderr("done")))
      }
      "be aborted with cause failure attached once a failure is attached" in {
        val consolidation = started()
        consolidation.addFailure("core.test did not compile")
        consolidation.state.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.FailureAttached))
      }
    }

    "asked for a module" should {
      "return the same builder for the same name" in {
        val consolidation = started()
        consolidation.module(core) should be theSameInstanceAs consolidation.module(core)
      }
      "hold the module from first use" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.state.modules.map(_.name) shouldBe Vector(core)
      }
      "hold its modules ordered by name" in {
        val consolidation = started()
        consolidation.module(core)
        consolidation.module(api)
        consolidation.state.modules.map(_.name) shouldBe Vector(api, core)
      }
      "return the same builder to every thread that asks at once" in {
        val consolidation = started()
        val pool = Executors.newFixedThreadPool(8)
        try {
          given ExecutionContext = ExecutionContext.fromExecutor(pool)
          val ready = new CountDownLatch(1)
          val asked = Future.sequence((1 to 8).map(_ => Future { ready.await(); consolidation.module(core) }))
          ready.countDown()
          Await.result(asked, 10.seconds).distinct should have size 1
        } finally {
          pool.shutdownNow()
        }
      }
    }

    "given a line for a module or the root" should {
      "attach it to a module that has not ended" in {
        val consolidation = started()
        consolidation.module(core).start()
        consolidation.addToModuleOrRoot(core, stdout("compiling"))
        linesOf(consolidation) shouldBe ((Vector(stdout("compiling")), Vector.empty))
      }
      "add a module that does not exist, and attach the line to it" in {
        val consolidation = started()
        consolidation.addToModuleOrRoot(core, stdout("compiling"))
        linesOf(consolidation) shouldBe ((Vector(stdout("compiling")), Vector.empty))
      }
      "attach it to the root where the module has ended" in {
        val consolidation = started()
        consolidation.module(core).end()
        consolidation.addToModuleOrRoot(core, stdout("late"))
        linesOf(consolidation) shouldBe ((Vector.empty, Vector(stdout("late"))))
      }
      "attach it to the root where the module is ending on another thread" in {
        val clock = new ClockHoldingAnEnd
        val consolidation = started(clock)
        val module = consolidation.module(core)
        clock.armed = true
        val ending = startThread(module.end())
        clock.ending.await(10, TimeUnit.SECONDS) shouldBe true
        @volatile var added = Option.empty[Try[Unit]]
        val writing = startThread { added = Some(Try(consolidation.addToModuleOrRoot(core, stdout("late")))) }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (writing.getState != Thread.State.BLOCKED && System.nanoTime() < deadline)
          Thread.sleep(1)
        val stateWhileEnding = writing.getState
        clock.mayEnd.countDown()
        Seq(ending, writing).foreach(_.join(10000))
        stateWhileEnding shouldBe Thread.State.BLOCKED
        added shouldBe Some(Success(()))
        linesOf(consolidation) shouldBe ((Vector.empty, Vector(stdout("late"))))
      }
    }

    "ended" should {
      "read its end time from the clock" in {
        val clock = clockAt(1000L)
        val consolidation = started(clock)
        clock.setTo(2500L)
        consolidation.end()
        consolidation.state.duration shouldBe TimeRange(at(1000L), at(2500L))
      }
      "be complete" in {
        val consolidation = started()
        consolidation.end()
        consolidation.state.complete shouldBe true
      }
      "throw an exception if it is ended again" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.end()
      }
      "throw an exception if a selector is added" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.add(ModuleSelector("core", Vector(core)))
      }
      "throw an exception if a line is added" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.add(stdout("late"))
      }
      "throw an exception if a line is added for a module or the root, whether the module has ended, is open or does not exist" in {
        val consolidation = started()
        consolidation.module(core).end()
        consolidation.module(api)
        consolidation.end()
        Seq(core, api, ModuleName("util.test")).foreach { module =>
          an[IllegalStateException] should be thrownBy consolidation.addToModuleOrRoot(module, stdout("late"))
        }
        consolidation.state.modules.map(_.name) shouldBe Vector(api, core)
      }
      "throw an exception if a failure is added" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.addFailure("late")
      }
      "still return the builder of a module that exists" in {
        val consolidation = started()
        val module = consolidation.module(core)
        consolidation.end()
        consolidation.module(core) should be theSameInstanceAs module
      }
      "throw an exception if the builder of a module that does not exist is asked for" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.module(core)
      }
      "not add a module that does not exist when its builder is asked for" in {
        val consolidation = started()
        consolidation.end()
        an[IllegalStateException] should be thrownBy consolidation.module(core)
        consolidation.state.modules shouldBe empty
      }
    }

    "read" should {
      "give a state that later writes do not change" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        val earlier = consolidation.state
        run.add(stdout("later"))
        run.end()
        consolidation.module(api)
        consolidation.end()
        earlier.modules.map(_.name) shouldBe Vector(core)
        earlier.onlyRunOfCoreTest.output shouldBe empty
        earlier.onlyRunOfCoreTest.complete shouldBe false
        earlier.complete shouldBe false
      }
      "give the same state while nothing is written" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStarting")
        consolidation.state should be theSameInstanceAs consolidation.state
      }
      "reuse the state of a run that no write has changed" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, "run: RunStarting")
        val otherRun = consolidation.module(core).addRun(None)
        val earlier = consolidation.state.coreTest.runs.head
        otherRun.add(stdout("other"))
        consolidation.state.coreTest.runs.head should be theSameInstanceAs earlier
      }
      "build again the state of a run that a write has changed" in {
        val consolidation = started()
        val run = runOfCoreGiven(consolidation, "run: RunStarting")
        val earlier = consolidation.state.onlyRunOfCoreTest
        run.add(stdout("core"))
        consolidation.state.onlyRunOfCoreTest.output shouldBe Vector(RunOutput.Captured(stdout("core")))
        earlier.output shouldBe empty
      }
    }

    "written to from several threads while read" should {
      "give every reader whole writes, in the order in which each thread wrote them" in {
        val consolidation = started()
        val modules = (1 to 6).map(index => ModuleName(s"module$index.test"))
        val linesPerRun = 300
        val pool = Executors.newFixedThreadPool(modules.size + 3)
        try {
          given ExecutionContext = ExecutionContext.fromExecutor(pool)
          val writers = modules.map { name =>
            Future {
              val module = consolidation.module(name)
              module.start()
              val run = module.addRun(None)
              (1 to linesPerRun).foreach(line => run.add(stdout(line.toString)))
              run.end()
              module.end()
            }
          }
          val allWritten = Future.sequence(writers)
          val readers = (1 to 3).map { _ =>
            Future {
              var problems = Vector.empty[String]
              var linesSeen = Map.empty[ModuleName, Int]
              while (!allWritten.isCompleted) {
                consolidation.state.modules.foreach { module =>
                  module.runs.foreach { run =>
                    val lines = run.output.collect { case RunOutput.Captured(CapturedIO.Stdout(text)) => text }
                    if (lines != (1 to lines.size).map(_.toString)) problems :+= s"${module.name.value} holds lines out of order"
                    if (lines.size < linesSeen.getOrElse(module.name, 0)) problems :+= s"${module.name.value} lost lines"
                    if (run.complete && lines.size != linesPerRun) problems :+= s"${module.name.value} ended before its last line"
                    if (module.complete && !run.complete) problems :+= s"${module.name.value} ended before its run"
                    linesSeen = linesSeen.updated(module.name, lines.size)
                  }
                }
              }
              problems
            }
          }
          Await.result(allWritten, 30.seconds)
          Await.result(Future.sequence(readers), 30.seconds).flatten shouldBe empty
          val ended = consolidation.state
          ended.modules.map(_.runs.map(_.output.size)) shouldBe modules.map(_ => Vector(linesPerRun))
          ended.modules.map(_.complete).distinct shouldBe Vector(true)
        } finally {
          pool.shutdownNow()
          pool.awaitTermination(10, TimeUnit.SECONDS)
        }
      }
    }
  }
}
