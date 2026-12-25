package org.scalatest.mill

import mill.api.Logger
import mill.api.TaskCtx
import mill.api.daemon.internal.CompileProblemReporter
import mill.api.daemon.internal.TestReporter

private[mill] final class SampleTaskCtx(val dest: os.Path, val fork: TaskCtx.Fork.Api = new RecordingFork, val jobs: Int = 1) extends TaskCtx {

  def args: IndexedSeq[?] = IndexedSeq.empty

  def arg[T](index: Int): T = throw new IndexOutOfBoundsException(s"the task has no argument $index")

  def log: Logger = Logger.DummyLogger

  def env: Map[String, String] = Map.empty

  def workspace: os.Path = dest

  def offline: Boolean = true

  def fail(msg: String): Nothing = throw new IllegalStateException(msg)

  def reporter: Int => Option[CompileProblemReporter] = _ => None

  def testReporter: TestReporter = TestReporter.DummyTestReporter
}
