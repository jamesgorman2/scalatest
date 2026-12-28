package org.scalatest.mill

import mill.api.daemon.internal.CompileProblemReporter
import mill.javalib.api.internal.InternalJvmWorkerApi
import mill.javalib.api.internal.ZincOp

/**
 * Replaces Mill's JVM worker with one that can only discover tests. Each function returns class names.
 *
 * @param discoverTests handles `ZincOp.DiscoverTests`, which Mill's `discoveredTestClasses` task calls. It receives the test
 *                      classpath.
 * @param getTestTasks  handles `ZincOp.GetTestTasks`, which `scalatest/test` calls
 */
private[mill] final class DiscoveringJvmWorker(
    discoverTests: Seq[os.Path] => Seq[String] = _ => Nil,
    getTestTasks: ZincOp.GetTestTasks => Seq[String] = _ => Nil
) extends InternalJvmWorkerApi {

  def apply(
      op: ZincOp,
      javaHome: Option[os.Path],
      javaRuntimeOptions: Seq[String],
      reporter: Option[CompileProblemReporter],
      reportCachedProblems: Boolean
  )(using context: InternalJvmWorkerApi.Ctx): op.Response =
    op match {
      case discovery: ZincOp.DiscoverTests => discoverTests(discovery.testCp).asInstanceOf[op.Response]
      case discovery: ZincOp.GetTestTasks => getTestTasks(discovery).asInstanceOf[op.Response]
      case other => throw new UnsupportedOperationException(s"$other is not test discovery")
    }
}
