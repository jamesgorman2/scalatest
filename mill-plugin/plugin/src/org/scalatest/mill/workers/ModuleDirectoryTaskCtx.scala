package org.scalatest.mill.workers

import mill.api.TaskCtx

/** Makes Mill's test discovery use the module directory as its `dest`. */
private[mill] final class ModuleDirectoryTaskCtx(ctx: TaskCtx, moduleDirectory: os.Path) extends DelegatingTaskCtx(ctx) {

  override def dest: os.Path = moduleDirectory
}
