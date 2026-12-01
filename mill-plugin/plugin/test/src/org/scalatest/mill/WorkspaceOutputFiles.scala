package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.Assertions
import scala.collection.mutable

/** The build's workspace, in memory, as the test command's output files find it and leave it. */
private[mill] final class WorkspaceOutputFiles {

  private val filesWithoutDeletePermission = mutable.Set.empty[Path]
  private val filesBeforeTheTestCommand = mutable.Set.empty[Path]
  private val entriesOfFolders = mutable.Map.empty[Path, Set[String]]

  private val targets = new RecordingOutputTargets(
    undeletable = entriesOfFolders.contains,
    withoutDeletePermission = filesWithoutDeletePermission.contains,
    unwritable = path => filesBeforeTheTestCommand.exists(file => path.startsWith(file) && path != file)
  )

  def pathOf(file: String): Path = TestCommandUnderTest.workspaceRoot.resolve(file)

  def addFileWithoutDeletePermission(file: String): Unit = filesWithoutDeletePermission += pathOf(file)

  /** Adds a file that exists before the test command, which the test command may delete, and inside which no path can be written. */
  def addFile(file: String): Unit = filesBeforeTheTestCommand += pathOf(file)

  def addFolderHolding(folder: String, entries: String*): Unit = entriesOfFolders(pathOf(folder)) = entries.toSet

  /** Deletes the file, as something other than the test command does. */
  def delete(file: String): Unit = {
    val path = pathOf(file)
    filesBeforeTheTestCommand -= path
    targets.removeWritten(path)
  }

  def targetAt(path: Path, letter: OutputLetter): ConsolidatedOutputTarget = targets.at(path, letter)

  /** Whether a file exists at the path: one the test command wrote, or one that existed before it and that it did not delete. */
  def exists(file: String): Boolean = {
    val path = pathOf(file)
    val existedBefore = filesBeforeTheTestCommand.contains(path) || filesWithoutDeletePermission.contains(path)
    targets.written.contains(path) || (existedBefore && !targets.deleted.contains(path))
  }

  def folderHolds(folder: String, entry: String): Boolean = {
    val path = pathOf(folder)
    entriesOfFolders.get(path).exists(_.contains(entry)) && !targets.deleted.contains(path) && !targets.written.contains(path)
  }

  def text(file: String): String = targets.written.getOrElse(pathOf(file), Assertions.fail(s"no output was written to $file"))

  def linesWithoutColourOrIndent(file: String): Seq[String] =
    HumanReadableLines.withoutColourOrIndent(text(file).split(TestCommandUnderTest.lineSeparator).toSeq)

  def jsonRoot(file: String): JsonOutputRoot = JsonOutputRoot.read(text(file))
}
