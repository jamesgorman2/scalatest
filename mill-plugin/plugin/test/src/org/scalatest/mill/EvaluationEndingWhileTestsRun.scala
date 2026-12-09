package org.scalatest.mill

import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import scala.util.control.NonFatal

/**
 * A build that selects and checks modules as `build` does. Its run stands in for a Mill evaluation that ends while the
 * tests of `heldModule` are still running, and that does not enter another module's run before it ends:
 *
 *  - it enters the run of `heldModule` as `build` does, on a thread of its own, and waits until `held` has started;
 *  - it then throws `thrown` or, where it is not given, gives each module's failure as `build` does;
 *  - where `lateModule` is given, once the consolidation has failed, a thread enters that module's run as `build` does,
 *    imitating a task that Mill's executor starts after the evaluation has thrown.
 *
 * It releases `held` once the consolidation has failed and:
 *  - where `lateModule` is given, the late module's entry has returned;
 *  - otherwise, the thread that called `run` is parked.
 * If that never happens, `held` is never released and `held.shouldHaveBeenHeldUntilReleased` fails the test.
 */
private[mill] final class EvaluationEndingWhileTestsRun(
    build: TestCommandBuild[Unit],
    held: HeldModuleBody,
    heldModule: ModuleName,
    lateModule: Option[ModuleName],
    thrown: Option[Throwable]
) extends ForwardingTestCommandBuild(build) {

  override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): ModuleRun[Unit] => Option[String] = {
    val testCommandThread = Thread.currentThread()
    def enter(module: ModuleName): Unit = {
      val moduleRun = moduleRuns
        .find(_.module.name == module)
        .getOrElse(throw new IllegalArgumentException(s"the module runs do not include ${module.value}"))
      try {
        build.run(Seq(moduleRun), classGlobs, consolidation)
      } catch {
        // Mill catches what a task throws.
        case NonFatal(_) => ()
      }
    }
    lateModule match {
      // A test that enters a module run late tests the gate, not `scalatest/test`'s wait, so it must pass without the wait.
      case Some(module) =>
        val lateEntry = TestThreads.start(s"late entry of ${module.value}") {
          if (TestThreads.awaitCondition(consolidation.state.failed))
            enter(module)
        }
        held.releaseWhen(consolidation.state.failed && !lateEntry.isAlive)
      case None =>
        held.releaseWhenParked(testCommandThread, consolidation.state.failed)
    }
    TestThreads.start(s"tests of ${heldModule.value}")(enter(heldModule))
    held.awaitStart()
    thrown.foreach(throwable => throw throwable)
    build.run(Nil, classGlobs, consolidation)
  }
}
