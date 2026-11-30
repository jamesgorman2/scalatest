package org.scalatest.mill

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.Comparator
import org.scalatest.consolidation.ModuleName
import scala.util.Using

private[mill] object ModuleFolder {

  def inside(modulesFolder: Path, module: ModuleName): Path = {
    val normalisedModulesFolder = modulesFolder.normalize
    val moduleFolder = normalisedModulesFolder.resolve(module.value).normalize
    require(
      moduleFolder.startsWith(normalisedModulesFolder) && moduleFolder != normalisedModulesFolder,
      s"The module folder of ${module.value} must be a subfolder of $normalisedModulesFolder, but is $moduleFolder"
    )
    moduleFolder
  }

  /** Removes the module's folder inside `modulesFolder`, with all it holds, and creates it again, empty. */
  def cleared(modulesFolder: Path, module: ModuleName): Path = {
    val moduleFolder = inside(modulesFolder, module)
    if (Files.exists(moduleFolder, LinkOption.NOFOLLOW_LINKS)) {
      // A walk that follows no link deletes a link, not what it points to.
      Using.resource(Files.walk(moduleFolder))(paths => paths.sorted(Comparator.reverseOrder()).forEach(path => Files.delete(path)))
    }
    Files.createDirectories(moduleFolder)
  }
}
