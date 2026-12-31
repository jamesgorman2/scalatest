package org.scalatest.mill

import mill.api.PathRef
import mill.api.daemon.internal.TestReporter
import mill.javalib.api.internal.InternalJvmWorkerApi
import org.scalatest.mill.workers.JvmTestModuleInputs

private[mill] object SampleJvmTestModuleInputs {

  /**
   * The settings of a module that has one fork group, whose test worker runs `suites`.
   *
   * @param workspace the folder that holds the classes of the suites and the record of the tests that ran
   */
  def running(suites: Seq[SampleSuite], workspace: os.Path): JvmTestModuleInputs = {
    val classes = workspace / "classes"
    os.makeDir.all(classes)
    suites.foreach(_.writeTo(classes))
    of(forkGroups = Seq(suites.map(_.className))).copy(
      testClasspath = Seq(PathRef(classes)),
      testrunnerEntrypointClasspath = SampleTestRunner.classpath,
      forkEnv = Map(SampleBuild.workspaceVariable -> workspace.toString)
    )
  }

  /** The settings of a module whose classpaths are empty, so its tests can be laid out but not run. */
  def of(
      forkGroups: Seq[Seq[String]] = Nil,
      testParallelism: Boolean = false,
      testBatchFrameworkTasks: Boolean = false,
      jvmWorker: InternalJvmWorkerApi = new DiscoveringJvmWorker
  ): JvmTestModuleInputs =
    JvmTestModuleInputs(
      useArgsFile = false,
      forkArgs = Nil,
      scalalibClasspath = Nil,
      resources = Nil,
      testFramework = "org.scalatest.tools.Framework",
      runClasspath = Nil,
      testClasspath = Nil,
      forkGroups = forkGroups,
      testrunnerEntrypointClasspath = Nil,
      forkEnv = Map.empty,
      testSandboxWorkingDir = true,
      forkWorkingDir = os.pwd,
      javaHome = None,
      testParallelism = testParallelism,
      testLogLevel = TestReporter.LogLevel.Info,
      propagateEnv = true,
      jvmWorker = jvmWorker,
      discoveredClasses = None,
      testBatchFrameworkTasks = testBatchFrameworkTasks
    )
}
