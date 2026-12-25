package org.scalatest.mill

import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import scala.util.Using

/**
 * @param failureMessage the message the test fails with, or `None` where it succeeds
 * @param writesFile     the file that the test writes, relative to the working directory of its worker. It must be inside the
 *                       build's folder.
 * @param heldUntilRun   the test that must have ended, in any module's worker, before this one goes on
 * @param tags           the test's tags, such as `samples.Slow`
 * @param checksFile     the file, absolute or relative to the working directory of the test's worker, that the test looks
 *                       for as it starts. The test writes `<file> exists` or `<file> does not exist` to stdout.
 */
private[mill] final case class SampleTest(
    name: String,
    failureMessage: Option[String] = None,
    stdoutLines: Seq[String] = Nil,
    writesFile: Option[String] = None,
    heldUntilRun: Option[SampleTestName] = None,
    tags: Set[String] = Set.empty,
    checksFile: Option[String] = None
)

private[mill] final case class SampleTestName(suite: String, test: String)

/** A suite as data, which the compile of a `SampleModule`'s tests writes and its test workers read. */
private[mill] final case class SampleSuite(name: String, tests: Seq[SampleTest]) {

  def className: String = s"samples.$name"

  def writeTo(classes: os.Path): Unit =
    Using.resource(new ObjectOutputStream(os.write.outputStream(classes / s"$className${ SampleSuite.extension }")))(_.writeObject(this))
}

private[mill] object SampleSuite {

  private val extension: String = ".sample"

  def classNamesIn(classpath: Seq[os.Path]): Seq[String] =
    classpath.filter(os.isDir(_)).flatMap(os.list(_)).map(_.last).filter(_.endsWith(extension)).map(_.stripSuffix(extension))

  def readFrom(classpath: Seq[os.Path], className: String): SampleSuite = {
    val file = classpath.map(_ / s"$className$extension").find(os.exists(_)).getOrElse(throw new ClassNotFoundException(className))
    Using.resource(new ObjectInputStream(os.read.inputStream(file)))(_.readObject().asInstanceOf[SampleSuite])
  }
}
