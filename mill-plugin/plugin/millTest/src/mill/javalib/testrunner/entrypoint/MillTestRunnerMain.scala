package mill.javalib.testrunner.entrypoint

import mill.api.daemon.internal.TestReporter
import mill.javalib.testrunner.TestArgs
import mill.javalib.testrunner.TestResult
import mill.javalib.testrunner.TestRunnerUtils
import org.scalatest.mill.SampleTestWorker

/**
 * Takes the place of Mill's own main class of the same name in the worker process of a `SampleModule`'s tests. It claims
 * test classes and writes `out.json` as Mill's does, but runs each class as the `SampleSuite` it names.
 *
 * Mill starts these tests themselves with its own main class only because its jar comes before the test classes on their
 * class path. If that order changes, `plugin.millTest` fails to start.
 */
object MillTestRunnerMain {

  def main(args: Array[String]): Unit = {
    val testArgs = upickle.read[TestArgs](os.read(os.Path(args(1))))
    SampleTestWorker.run(testArgs.arguments, testArgs.testCp, testClasses(testArgs).tapEach(logStart(testArgs.logLevel, _)))
    // The consolidation takes the tests' results from the event log, not from here.
    os.write(testArgs.outputPath, upickle.write(("", Seq.empty[TestResult])))
  }

  private def logStart(logLevel: TestReporter.LogLevel, className: String): Unit =
    if (logLevel == TestReporter.LogLevel.Debug) System.err.println(s"Running Test Class $className")

  /** Each class is claimed only when it is about to run, so that the workers of one queue share its classes. */
  private def testClasses(testArgs: TestArgs): Iterator[String] =
    testArgs.globSelectors match {
      case Left(batch) => batch.iterator
      case Right((firstClass, queue, claimFolder)) =>
        firstClass.iterator ++ os.list(queue).iterator.flatMap(TestRunnerUtils.claimFile(_, claimFolder))
    }
}
