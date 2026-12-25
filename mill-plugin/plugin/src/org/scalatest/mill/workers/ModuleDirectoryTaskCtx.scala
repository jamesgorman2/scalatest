package org.scalatest.mill.workers

import mill.api.TaskCtx

/** Pass Mill's test discovery the module's output directory. */
private[mill] final class ModuleDirectoryTaskCtx(ctx: TaskCtx, moduleDirectory: os.Path) extends DelegatingTaskCtx(ctx) {

  override def dest: os.Path = moduleDirectory
}
