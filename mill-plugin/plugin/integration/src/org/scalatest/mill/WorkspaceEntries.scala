package org.scalatest.mill

final class WorkspaceEntries(workspace: os.Path) {

  def writeFile(path: os.SubPath, text: String): Unit = os.write(workspace / path, text)

  def makeFolder(path: os.SubPath): Unit = os.makeDir(workspace / path)

  def removeAnythingAt(path: os.SubPath): Unit = os.remove.all(workspace / path)
}
