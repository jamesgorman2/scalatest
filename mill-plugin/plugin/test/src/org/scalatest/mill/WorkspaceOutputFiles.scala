package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.Assertions
import scala.collection.mutable

private[mill] final class WorkspaceOutputFiles {

  private val filesWithoutDeletePermission = mutable.Set.empty[Path]

  private val filesBeforeTheTestCommand = mutable.Set.empty[Path]

  private val targets = new RecordingOutputTargets(withoutDeletePermission = filesWithoutDeletePermission.contains)

  def pathOf(file: String): Path = TestCommandUnderTest.workspaceRoot.resolve(file)

  def addFileWithoutDeletePermission(file: String): Unit = filesWithoutDeletePermission += pathOf(file)

  def addFile(file: String): Unit = filesBeforeTheTestCommand += pathOf(file)

  /** Whether a file exists at the path: one the test command wrote, or one that existed before it and that it did not delete. */
  def exists(file: String): Boolean = {
    val path = pathOf(file)
    val existedBefore = filesBeforeTheTestCommand.contains(path) || filesWithoutDeletePermission.contains(path)
    targets.written.contains(path) || (existedBefore && !targets.deleted.contains(path))
  }

  def targetAt(path: Path, letter: OutputLetter): ConsolidatedOutputTarget = targets.at(path, letter)

  def text(file: String): String = targets.written.getOrElse(pathOf(file), Assertions.fail(s"no output was written to $file"))

  def linesWithoutColourOrIndent(file: String): Seq[String] =
    HumanReadableLines.withoutColourOrIndent(text(file).split(TestCommandUnderTest.lineSeparator).toSeq)

  def jsonRoot(file: String): JsonOutputRoot = JsonOutputRoot.read(text(file))
}
