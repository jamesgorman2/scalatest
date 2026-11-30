package org.scalatest.mill.filesystem

import java.nio.file.Files
import java.nio.file.Path
import org.scalatest.consolidation.ModuleName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ModuleFolder
import org.scalatest.mill.TemporaryFolder
import scala.jdk.CollectionConverters.*
import scala.util.Using

@FileSystemTest
final class ModuleFolderClearingSpec extends AnyFreeSpec with should.Matchers {

  private def entriesOf(folder: Path): Seq[Path] = Using.resource(Files.list(folder))(_.iterator.asScala.toSeq)

  "Clearing a module's folder on the file system" - {
    "leaves the folder in place, empty, where an earlier run left a file in it" in {
      TemporaryFolder.within("module-folder-clearing") { modulesFolder =>
        val moduleFolder = modulesFolder.resolve("core.test")
        val workerFolder = Files.createDirectories(moduleFolder.resolve("worker-0"))
        Files.writeString(workerFolder.resolve("events.log"), "left over")
        ModuleFolder.cleared(modulesFolder, ModuleName("core.test"))
        Files.isDirectory(moduleFolder) shouldBe true
        entriesOf(moduleFolder) shouldBe empty
      }
    }

    "creates the folder, empty, where no earlier run left one" in {
      TemporaryFolder.within("module-folder-clearing") { modulesFolder =>
        val moduleFolder = modulesFolder.resolve("core.test")
        ModuleFolder.cleared(modulesFolder, ModuleName("core.test"))
        Files.isDirectory(moduleFolder) shouldBe true
        entriesOf(moduleFolder) shouldBe empty
      }
    }
  }
}
