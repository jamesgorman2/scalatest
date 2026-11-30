package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.Assertions
import scala.collection.mutable

private[mill] final class WorkspaceOutputFiles {

  private val filesWithoutDeletePermission = mutable.Set.empty[Path]

  // Built when the test command first reaches a file, after the scenario's Given steps have placed the files.
  private lazy val targets = new RecordingOutputTargets(withoutDeletePermission = filesWithoutDeletePermission.toSet)

  def pathOf(file: String): Path = TestCommandUnderTest.workspaceRoot.resolve(file)

  def addFileWithoutDeletePermission(file: String): Unit = filesWithoutDeletePermission += pathOf(file)

  def targetAt(path: Path, letter: OutputLetter): ConsolidatedOutputTarget = targets.at(path, letter)

  def text(file: String): String = targets.written.getOrElse(pathOf(file), Assertions.fail(s"no output was written to $file"))

  def linesWithoutColourOrIndent(file: String): Seq[String] =
    HumanReadableLines.withoutColourOrIndent(text(file).split(TestCommandUnderTest.lineSeparator).toSeq)

  def jsonRoot(file: String): JsonOutputRoot = JsonOutputRoot.read(text(file))
}
