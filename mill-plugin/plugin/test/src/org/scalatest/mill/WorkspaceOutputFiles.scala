package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.Assertions
import scala.collection.mutable

/** The build's workspace, in memory, as `scalatest/test`'s output files find it and leave it. */
private[mill] final class WorkspaceOutputFiles {

  private val filesBeforeScalatestTest = mutable.Set.empty[Path]
  private val entriesOfFolders = mutable.Map.empty[Path, Set[String]]

  private val targets = new RecordingOutputTargets(
    undeletable = entriesOfFolders.contains,
    unwritable = path => filesBeforeScalatestTest.exists(file => path.startsWith(file) && path != file)
  )

  def pathOf(file: String): Path = TestCommandUnderTest.workspaceRoot.resolve(file)

  /**
   * Adds a file that exists before `scalatest/test`, which `scalatest/test` may delete, and inside which a path cannot
   * be written.
   */
  def addFile(file: String): Unit = filesBeforeScalatestTest += pathOf(file)

  def addFolderHolding(folder: String, entries: String*): Unit = entriesOfFolders(pathOf(folder)) = entries.toSet

  /** Deletes the file, as something other than `scalatest/test` does. */
  def delete(file: String): Unit = {
    val path = pathOf(file)
    filesBeforeScalatestTest -= path
    targets.removeWritten(path)
  }

  def targetAt(path: Path, letter: OutputLetter): ConsolidatedOutputTarget = targets.at(path, letter)

  /** Whether a file exists at the path: one `scalatest/test` wrote, or one that existed before it and that it did not delete. */
  def exists(file: String): Boolean = {
    val path = pathOf(file)
    targets.written.contains(path) || (filesBeforeScalatestTest.contains(path) && !targets.deleted.contains(path))
  }

  def folderHolds(folder: String, entry: String): Boolean = {
    val path = pathOf(folder)
    entriesOfFolders.get(path).exists(_.contains(entry)) && !targets.deleted.contains(path) && !targets.written.contains(path)
  }

  def text(file: String): String = targets.written.getOrElse(pathOf(file), Assertions.fail(s"output was not written to $file"))

  def linesWithoutColourOrIndent(file: String): Seq[String] =
    HumanReadableLines.withoutColourOrIndent(text(file).split(TestCommandUnderTest.lineSeparator).toSeq)

  def jsonRoot(file: String): JsonOutputRoot = JsonOutputRoot.read(text(file))
}
