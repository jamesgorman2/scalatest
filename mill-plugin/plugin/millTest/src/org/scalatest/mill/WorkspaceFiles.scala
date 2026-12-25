package org.scalatest.mill

/** The files in the workspace of a build, each named by its path from the workspace root, as an `-f` names one. */
private[mill] final class WorkspaceFiles(workspace: os.Path) {

  def pathOf(file: String): os.Path = os.FilePath(file).resolveFrom(workspace)

  def add(file: String): Unit = os.write(pathOf(file), "written before scalatest/test", createFolders = true)

  def addFolderHolding(folder: String, entries: String*): Unit = entries.foreach(entry => add(s"$folder/$entry"))

  def delete(file: String): Unit = os.remove(pathOf(file), checkExists = true)

  def exists(file: String): Boolean = os.exists(pathOf(file))

  def text(file: String): String = os.read(pathOf(file))

  def linesWithoutColourOrIndent(file: String): Seq[String] = HumanReadableLines.withoutColourOrIndent(os.read.lines(pathOf(file)))

  def jsonRoot(file: String): JsonOutputRoot = JsonOutputRoot.read(text(file))
}
