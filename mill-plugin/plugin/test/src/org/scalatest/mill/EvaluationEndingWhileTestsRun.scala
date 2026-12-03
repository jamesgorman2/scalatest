package org.scalatest.mill

import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import scala.util.control.NonFatal

/**
 * A build that selects and checks modules as `build` does. Its run stands in for a Mill evaluation that ends while the
 * tests of `heldModule` are still running, and that enters no other module's run before it ends:
 *
 *  - it enters the run of `heldModule` as `build` does, on a thread of its own, and waits until `held` has started;
 *  - it then throws `thrown` or, where none is given, gives each module's failure as `build` does;
 *  - where `lateModule` is given, a thread enters that module's run as `build` does once the consolidation has failed,
 *    as a task that Mill's executor starts after the evaluation has thrown.
 *
 * It releases `held` once the consolidation has failed and, where `lateModule` is given, the late module's entry has
 * returned or, where none is given, the thread that called `run` is parked. Where that never happens, `held` is never
 * released, and the check that `held` was held until its release fails the test.
 */
private[mill] final class EvaluationEndingWhileTestsRun(
    build: TestCommandBuild[Unit],
    held: HeldModuleBody,
    heldModule: ModuleName,
    lateModule: Option[ModuleName],
    thrown: Option[Throwable]
) extends ForwardingTestCommandBuild(build) {

  override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
    val testCommandThread = Thread.currentThread()
    def enter(module: ModuleName): Unit = {
      val moduleRun = moduleRuns.find(_.module.name == module).getOrElse(throw new IllegalArgumentException(s"no module run of ${module.value}"))
      try {
        build.run(Seq(moduleRun), classGlobs, consolidation)
      } catch {
        // Mill catches what a task throws.
        case NonFatal(_) => ()
      }
    }
    val lateEntry = lateModule.map { module =>
      TestThreads.start(s"late entry of ${module.value}") {
        if (TestThreads.awaitCondition(consolidation.state.failed))
          enter(module)
      }
    }
    // A test that enters a module run late tests the gate, not the test command's wait, so it must pass without the wait.
    def releasable: Boolean =
      consolidation.state.failed && (lateEntry match {
        case Some(entry) => !entry.isAlive
        case None => TestThreads.isParked(testCommandThread)
      })
    TestThreads.start(s"release of ${heldModule.value}") {
      if (TestThreads.awaitCondition(releasable))
        held.release()
    }
    TestThreads.start(s"tests of ${heldModule.value}")(enter(heldModule))
    held.awaitStart()
    thrown.foreach(throwable => throw throwable)
    build.run(Nil, classGlobs, consolidation)
  }
}
