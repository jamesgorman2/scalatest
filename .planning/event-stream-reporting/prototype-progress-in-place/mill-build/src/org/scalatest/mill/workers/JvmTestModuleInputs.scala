package org.scalatest.mill.workers

import mill.api.{PathRef, Task, TaskCtx}
import mill.api.daemon.internal.TestReporter
import mill.javalib.{TestModule, TestModuleUtil}
import mill.javalib.api.internal.{InternalJvmWorkerApi, ZincOp}
import org.scalatest.events.TestClassName
import org.scalatest.mill.workers.WorkerLogLevel.clamped

/** The module settings that Mill's `testForked` starts workers with. */
private[mill] final case class JvmTestModuleInputs(
  useArgsFile:                   Boolean,
  forkArgs:                      Seq[String],
  scalalibClasspath:             Seq[PathRef],
  resources:                     Seq[PathRef],
  testFramework:                 String,
  runClasspath:                  Seq[PathRef],
  testClasspath:                 Seq[PathRef],
  forkGroups:                    Seq[Seq[String]],
  testrunnerEntrypointClasspath: Seq[PathRef],
  forkEnv:                       Map[String, String],
  testSandboxWorkingDir:         Boolean,
  forkWorkingDir:                os.Path,
  javaHome:                      Option[os.Path],
  testParallelism:               Boolean,
  testLogLevel:                  TestReporter.LogLevel,
  propagateEnv:                  Boolean,
  jvmWorker:                     InternalJvmWorkerApi,
  discoveredClasses:             Option[Seq[(String, Int)]],
  testBatchFrameworkTasks:       Boolean,
) {

  def testForkGroups: Seq[Seq[TestClassName]] = forkGroups.map(_.map(TestClassName(_)))

  /** Run Mill's test discovery. The result is not filtered by the suite matchers. */
  def discoverTestClasses(arguments: Seq[String], ctx: TaskCtx): Set[TestClassName] =
    jvmWorker
      .apply(
        ZincOp.GetTestTasks(
          (runClasspath ++ testrunnerEntrypointClasspath).map(_.path),
          testClasspath.map(_.path),
          testFramework,
          Seq.empty,
          arguments,
          discoveredClasses,
        ),
        javaHome = javaHome,
      )(using ctx)
      .map(TestClassName(_))
      .toSet

  def testModuleUtil(arguments: Seq[String], ctx: TaskCtx): TestModuleUtil =
    new TestModuleUtil(
      useArgsFile,
      forkArgs,
      Nil,
      scalalibClasspath,
      resources,
      testFramework,
      runClasspath,
      testClasspath,
      arguments,
      forkGroups,
      testrunnerEntrypointClasspath,
      forkEnv,
      testSandboxWorkingDir,
      forkWorkingDir,
      // `scalatest/test` does not write a JUnit XML report, whatever the module's `testReportXml`.
      None,
      javaHome,
      testParallelism,
      testLogLevel.clamped,
      propagateEnv,
      jvmWorker,
      discoveredClasses,
      testBatchFrameworkTasks
    )(using ctx)
}

private[mill] object JvmTestModuleInputs {

  def task(module: TestModule): Task[JvmTestModuleInputs] = {
    val discoveredClasses = discoveredClassesTask(module)
    Task.Anon {
      JvmTestModuleInputs(
        module.testUseArgsFile(),
        module.forkArgs(),
        module.jvmWorker().scalalibClasspath(),
        module.resources(),
        module.testFramework(),
        module.runClasspath(),
        module.testClasspath(),
        module.testForkGrouping(),
        module.jvmWorker().testrunnerEntrypointClasspath(),
        module.allForkEnv(),
        module.testSandboxWorkingDir(),
        module.forkWorkingDir(),
        module.javaHome().map(_.path),
        module.testParallelism(),
        module.testLogLevel(),
        module.propagateEnv(),
        module.jvmWorker().internalWorker(),
        discoveredClasses(),
        module.testBatchFrameworkTasks()
      )
    }
  }

  private def discoveredClassesTask(module: TestModule): Task[Option[Seq[(String, Int)]]] =
    // `aheadOfTimeDiscoveredTestClassesIfNeeded` is protected, but compiles to a public method.
    classOf[TestModule]
      .getMethod("aheadOfTimeDiscoveredTestClassesIfNeeded")
      .invoke(module)
      .asInstanceOf[Task[Option[Seq[(String, Int)]]]]
}
