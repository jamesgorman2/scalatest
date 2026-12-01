package org.scalatest.mill

final class WorkspaceEntries(workspace: os.Path) {

  def removeAnythingAt(path: os.SubPath): Unit = os.remove.all(workspace / path)
}
