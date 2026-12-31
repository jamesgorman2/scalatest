package org.scalatest.mill

import mill.javalib.testrunner.TestResult
import org.scalatest.arguments.Arguments
import org.scalatest.arguments.SuiteAndTestSelectionArgument.TestSelector
import org.scalatest.arguments.TestEventLogFileArgument
import org.scalatest.events.TestClassName
import org.scalatest.tools.Framework
import sbt.testing.Status

/**
 * Runs sample suites in a test worker's process, writing the event log that ScalaTest would. It does not halt on failure,
 * even if its arguments tell it to.
 *
 * @param workspace the root folder of the build, outside which no test writes a file
 */
private[mill] final class SampleTestWorker(eventLogFile: os.Path, workspace: os.Path, testsRun: SampleTestsRun) {

  /** Returns the result of each test that ran, in the form in which Mill's own worker writes it. */
  def run(suites: Iterator[SampleSuite]): Seq[TestResult] = {
    val process = ProcessHandle.current
    write(EventLogs.runStartedBy(process.pid, process.info.startInstant.get.toString))
    writeEvent(EventLogs.runStarting(testCount = 0))
    val results = suites.flatMap(run).toVector
    writeEvent(EventLogs.runCompleted)
    write(EventLogs.runEndedCompleted)
    results
  }

  private def run(suite: SampleSuite): Seq[TestResult] = {
    val eventLog = new SuiteEventLog(suite.className, suite.tests.map(_.name))
    write(EventLogs.testClassStarting(TestClassName(suite.className)))
    write(eventLog.structure)
    writeEvent(eventLog.suiteStarting)
    suite.tests.foreach(test => run(SampleTestName(suite.name, test.name), test, eventLog))
    writeEvent(eventLog.suiteCompleted)
    suite.tests.map { test =>
      val status = if (test.failureMessage.isEmpty) Status.Success else Status.Failure
      TestResult(suite.className, test.name, duration = 0, status.toString)
    }
  }

  private def run(name: SampleTestName, test: SampleTest, eventLog: SuiteEventLog): Unit = {
    writeEvent(eventLog.testStarting(test.name))
    test.checksFile.foreach(file => println(s"$file ${ if (os.exists(os.Path(file, os.pwd))) "exists" else "does not exist" }"))
    test.heldUntilRun.foreach(testsRun.await)
    test.stdoutLines.foreach(println)
    test.writesFile.foreach(writeFile)
    test.failureMessage match {
      case Some(message) => writeEvent(eventLog.testFailed(test.name, message))
      case None => writeEvent(eventLog.testSucceeded(test.name))
    }
    testsRun.record(name)
  }

  private def writeFile(file: String): Unit = {
    val path = withoutLinks(os.pwd) / os.RelPath(file)
    require(path.startsWith(withoutLinks(workspace)), s"$path is outside the build's folder, $workspace")
    os.write(path, "", createFolders = true)
  }

  // On macOS the temporary folder is reached through a link, which the working directory of a process does not show.
  private def withoutLinks(folder: os.Path): os.Path = os.Path(folder.toNIO.toRealPath())

  private def writeEvent(lineAt: Long => String): Unit = write(lineAt(System.currentTimeMillis))

  private def write(line: String): Unit = os.write.append(eventLogFile, s"$line\n")
}

object SampleTestWorker {

  /**
   * @param arguments     the ScalaTest arguments of the run, which name its event log file
   * @param testClasspath the folders that hold the sample suites
   * @param classNames    the class name of each sample suite to run
   * @return the result of each test that ran
   */
  def run(arguments: Seq[String], testClasspath: Seq[os.Path], classNames: Iterator[String]): Seq[TestResult] = {
    val workspace = os.Path(sys.env(SampleBuild.workspaceVariable))
    new SampleTestWorker(
      eventLogFile = os.Path(arguments(arguments.indexOf(TestEventLogFileArgument.Parser.flag) + 1)),
      workspace = workspace,
      testsRun = SampleBuild.testsRunIn(workspace)
    ).run(classNames.map(SampleSuite.readFrom(testClasspath, _)).map(selectedTests(arguments)))
  }

  /**
   * Leave out the tests that ScalaTest leaves out for the `-n`, `-l`, `-t`, `-z` and `--suite-test` among the arguments. A
   * test that matches an `-n`, a `-t`, a `-z` or a `--suite-test` of its suite runs, unless it matches an `-l`.
   */
  private def selectedTests(arguments: Seq[String])(suite: SampleSuite): SampleSuite =
    Framework.argumentParser.split(arguments.takeWhile(_ != TestEventLogFileArgument.Parser.flag)) match {
      case parsed: Arguments.Parsed =>
        val tagsToInclude = parsed.tagsToIncludeArgument.fold(Set.empty[String])(_.tags)
        val tagsToExclude = parsed.tagsToExcludeArgument.fold(Set.empty[String])(_.tags)
        val selectorsOfSuite = parsed.suiteTestArgument.toSeq.flatMap(_.tests).filter(_.suiteClassName == suite.className).map(_.test)
        val selectors = parsed.suiteAndTestSelectionArgument.toSeq.flatMap(_.tests) ++ selectorsOfSuite
        def isIncluded(test: SampleTest): Boolean =
          (tagsToInclude.isEmpty && selectors.isEmpty) || test.tags.exists(tagsToInclude) || selectors.exists(selects(_, test))
        suite.copy(tests = suite.tests.filter(test => isIncluded(test) && !test.tags.exists(tagsToExclude)))
      case rejected => throw new IllegalArgumentException(s"ScalaTest rejects the arguments: $rejected")
    }

  private def selects(selector: TestSelector, test: SampleTest): Boolean =
    selector match {
      case TestSelector.Name(name) => test.name == name
      case TestSelector.NameSubstring(substring) => test.name.contains(substring)
    }
}
