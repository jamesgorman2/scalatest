package org.scalatest.mill.evaluation

import mill.api.Discover
import mill.api.Result
import mill.api.Task
import mill.api.Task.Simple as T
import org.scalatest.mill.SampleBuild

private[evaluation] final class BuildWithATaskPerOutcome(workspace: os.Path) extends SampleBuild(workspace) {

  def succeeding: T[Int] = Task { 1 }

  def failing: T[Int] = Task { Result.Failure("the disk is full") }

  def throwingAFatalError: T[Int] = Task { throw new OutOfMemoryError("Java heap space") }

  lazy val millDiscover: Discover = Discover[this.type]
}
