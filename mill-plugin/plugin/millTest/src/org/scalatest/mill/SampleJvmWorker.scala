package org.scalatest.mill

import java.io.File
import mill.api.Discover
import mill.api.ExternalModule
import mill.api.PathRef
import mill.api.Task
import mill.api.Task.Simple as T
import mill.api.Task.Worker
import mill.javalib.JvmWorkerModule
import mill.javalib.api.internal.InternalJvmWorkerApi
import mill.javalib.testrunner.entrypoint.MillTestRunnerMain

/** Mill's JVM worker for a `SampleModule`: it discovers sample suites, and its test workers run them. */
private[mill] object SampleJvmWorker extends ExternalModule, JvmWorkerModule {

  override def scalalibClasspath: T[Seq[PathRef]] = Task { Seq.empty[PathRef] }

  override def testrunnerEntrypointClasspath: T[Seq[PathRef]] = Task { SampleTestRunner.classpath }

  override def internalWorker: Worker[InternalJvmWorkerApi] = Task.Worker {
    new DiscoveringJvmWorker(discoverTests = SampleSuite.classNamesIn, getTestTasks = discovery => testTasksIn(discovery.testCp))
  }

  private def testTasksIn(testClasspath: Seq[os.Path]): Seq[String] = {
    SampleDiscoveryFailure.readFrom(testClasspath).foreach(message => throw new IllegalStateException(message))
    SampleSuite.classNamesIn(testClasspath)
  }

  lazy val millDiscover: Discover = Discover[this.type]
}

/** The `MillTestRunnerMain` of these tests, which runs sample suites in a test worker's process. */
private[mill] object SampleTestRunner {

  def classpath: Seq[PathRef] = {
    // Mill's own `MillTestRunnerMain` is also on the class path of these tests, so the folder of this one goes first.
    val sampleMain = os.Path(new File(MillTestRunnerMain.getClass.getProtectionDomain.getCodeSource.getLocation.toURI))
    val classpath = System.getProperty("java.class.path").split(File.pathSeparator).toSeq.map(os.Path(_, os.pwd))
    (sampleMain +: classpath).map(PathRef(_, quick = true))
  }
}

/** The failure of a module's test discovery, which the compile of the module's tests writes to their classes. */
private[mill] object SampleDiscoveryFailure {

  private val fileName: String = "discovery-failure"

  def writeTo(classes: os.Path, message: String): Unit = os.write(classes / fileName, message)

  def readFrom(classpath: Seq[os.Path]): Option[String] = classpath.map(_ / fileName).find(os.exists(_)).map(os.read(_))
}
