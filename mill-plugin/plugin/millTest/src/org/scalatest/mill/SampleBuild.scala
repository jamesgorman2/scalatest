package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import mill.api.DummyInputStream
import mill.api.Evaluator
import mill.api.ExecResult
import mill.api.Result
import mill.api.SystemStreamsUtils
import mill.javalib.testrunner.TestArgs
import mill.testkit.TestRootModule
import mill.testkit.UnitTester
import org.scalatest.arguments.TestEventLogFileArgument

/**
 * A Mill build whose modules a spec defines, as in a `build.mill`. It runs commands, such as the real `scalatest/test`,
 * in Mill's own evaluator, and each test worker in its own process.
 *
 * @param workspace the build's root folder
 */
private[mill] abstract class SampleBuild(val workspace: os.Path)(using sourcecode.Enclosing, sourcecode.Line, sourcecode.File)
    extends TestRootModule(workspace) {

  SampleRepository.writeTo(workspace)

  /**
   * Run `mill scalatest/test`.
   *
   * @param arguments the arguments after `scalatest/test`, as a user types them
   */
  def scalatestTest(arguments: String*): CommandRun = run("scalatest/test" +: arguments)

  /**
   * Run `mill` with a command, such as a `ConsolidatedTest` module's name.
   *
   * @param command   the command and its arguments, as a user types them
   * @param keepGoing whether Mill's `--keep-going` is given
   * @param threads   the maximum number of tasks that run at once, as in `withEvaluator`
   */
  def run(command: Seq[String], keepGoing: Boolean = false, threads: Int = 4): CommandRun = {
    SampleBuild.testsRunIn(workspace).clear()
    val stdout = new ByteArrayOutputStream
    val stderr = new ByteArrayOutputStream
    val result = withEvaluator(failFast = !keepGoing, threads = threads, stdout = stdout, stderr = stderr) { evaluator =>
      SampleBuild.resultOf(evaluator.evaluate(command))
    }
    CommandRun(result, stdout.toString(StandardCharsets.UTF_8), stderr.toString(StandardCharsets.UTF_8))
  }

  /**
   * Give Mill's evaluator for this build to `test`.
   *
   * @param failFast whether the evaluator stops dispatching tasks once one fails, as Mill's does without `--keep-going`
   * @param threads  how many tasks can run at once. With 1, the tasks run one after another, in the order of the goals.
   * @param stdout   what takes the stdout of Mill's console
   * @param stderr   what takes the stderr of Mill's console
   */
  def withEvaluator[A](failFast: Boolean = true, threads: Int = 4, stdout: OutputStream = System.out, stderr: OutputStream = System.err)(
      test: Evaluator => A
  ): A =
    SystemStreamsUtils.withTopLevelSystemStreamProxy {
      val tester = new UnitTester(
        module = this,
        sourceRoot = None,
        resetSourcePath = false,
        failFast = failFast,
        threads = Some(threads),
        outStream = new PrintStream(stdout, true, StandardCharsets.UTF_8),
        errStream = new PrintStream(stderr, true, StandardCharsets.UTF_8),
        inStream = DummyInputStream,
        debugEnabled = false,
        env = sys.env,
        offline = false
      )
      tester.scoped { _ =>
        try {
          test(tester.evaluator)
        } finally {
          tester.logger.close()
          tester.ec.foreach(_.shutdown())
        }
      }
    }

  /** The arguments that each test worker of the module received before the one that names its event log. */
  def testArgumentsOfWorkers(module: String): Seq[Seq[String]] =
    argumentsOfWorkers(module).map(_.takeWhile(_ != TestEventLogFileArgument.Parser.flag))

  /** The arguments that each test worker of the module received after the one that names its event log. */
  def argumentsOfWorkersAfterEventLog(module: String): Seq[Seq[String]] =
    argumentsOfWorkers(module).map(_.dropWhile(_ != TestEventLogFileArgument.Parser.flag).drop(2))

  private def argumentsOfWorkers(module: String): Seq[Seq[String]] =
    os.walk(workspace / "out")
      .filter(file => file.last == "testargs" && file.segments.contains(module))
      .map(file => upickle.read[TestArgs](os.read(file)).arguments)

  /** The tests that the last command ran. */
  def testsRun: Set[SampleTestName] = SampleBuild.testsRunIn(workspace).all

  /** Wait until a test worker of the command that is running has run the test. Fail after 30 seconds. */
  def awaitTest(test: SampleTestName): Unit = SampleBuild.testsRunIn(workspace).await(test)

  /** How many times the last command ran each test that it ran. */
  def timesEachTestRan: Map[SampleTestName, Int] = SampleBuild.testsRunIn(workspace).timesEachRan
}

private[mill] object SampleBuild {

  /** Make a build in a new workspace, which is deleted once `test` ends. */
  def within[B <: SampleBuild, A](build: os.Path => B)(test: B => A): A =
    TemporaryFolder.within("scalatest-mill-")(workspace => test(build(workspace)))

  /** The environment variable that tells a test worker the build's root folder. */
  val workspaceVariable: String = "SAMPLE_BUILD_WORKSPACE"

  def testsRunIn(workspace: os.Path): SampleTestsRun = new SampleTestsRun(workspace / "tests-run")

  private def resultOf(evaluation: Result[Evaluator.Result[Any]]): Either[String, Unit] =
    evaluation match {
      case failure: Result.Failure => Left(failure.error)
      case Result.Success(evaluated) =>
        evaluated.executionResults.results.head match {
          case ExecResult.Success(_) => Right(())
          case ExecResult.Failure(message, _) => Left(message)
          case other => Left(other.toString)
        }
    }
}

/**
 * @param result `Left` where the command failed, with the failure that Mill reports for it
 * @param stdout what reached the stdout of Mill's console, which includes the output of an `-o`
 * @param stderr what reached the stderr of Mill's console
 */
private[mill] final case class CommandRun(result: Either[String, Unit], stdout: String, stderr: String) {

  def stdoutWithoutColourOrIndent: Seq[String] = HumanReadableLines.withoutColourOrIndent(stdout.linesIterator.toSeq)

  /** The modules in the command's failure message whose names end in `.test`. Empty if the command succeeded. */
  def testModulesNamedInFailure: Seq[String] = result.left.toSeq.flatMap(raw"\w+\.test\b".r.findAllIn(_))
}
