package org.scalatest.mill

import mill.api.Logger
import mill.api.TaskCtx
import mill.api.daemon.internal.CompileProblemReporter
import mill.api.daemon.internal.TestReporter

/** @param args the value of each task that the task takes as an input */
private[mill] final class SampleTaskCtx(
    val dest: os.Path,
    val fork: TaskCtx.Fork.Api = new RecordingFork,
    val jobs: Int = 1,
    val args: IndexedSeq[?] = IndexedSeq.empty,
    val log: Logger = Logger.DummyLogger
) extends TaskCtx {

  def arg[T](index: Int): T = args(index).asInstanceOf[T]

  def env: Map[String, String] = Map.empty

  def workspace: os.Path = dest

  def offline: Boolean = true

  def fail(msg: String): Nothing = throw new IllegalStateException(msg)

  def reporter: Int => Option[CompileProblemReporter] = _ => None

  def testReporter: TestReporter = TestReporter.DummyTestReporter
}
