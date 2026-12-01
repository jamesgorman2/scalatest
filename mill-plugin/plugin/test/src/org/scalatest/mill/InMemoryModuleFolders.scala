package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/** The test command's module folders, in memory: each holds the files written to it, by their paths inside it. */
private[mill] final class InMemoryModuleFolders {

  private val filesByModule = mutable.Map.empty[ModuleName, Map[Path, String]]

  def write(module: ModuleName, file: Path, text: String): Unit = filesByModule(module) = files(module).updated(file, text)

  def files(module: ModuleName): Map[Path, String] = filesByModule.getOrElse(module, Map.empty)

  def fileNames(module: ModuleName): Set[Path] = files(module).keySet.map(_.getFileName)

  /** Removes everything the module's folder holds, and gives the folder's path. */
  def cleared(module: ModuleName): Path = {
    filesByModule -= module
    TestCommandUnderTest.modulesFolder.resolve(module.value)
  }
}
