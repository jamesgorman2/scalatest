package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/** The test command's module folders, in memory: each holds the files written to it, by their paths inside it. */
private[mill] final class InMemoryModuleFolders {

  private val filesByModule = mutable.Map.empty[ModuleName, Map[String, String]]

  def write(module: ModuleName, file: String, text: String): Unit = filesByModule(module) = files(module).updated(file, text)

  def files(module: ModuleName): Map[String, String] = filesByModule.getOrElse(module, Map.empty)

  /** Removes everything the module's folder holds, and gives the folder's path. */
  def cleared(module: ModuleName): Path = {
    filesByModule -= module
    TestCommandUnderTest.modulesFolder.resolve(module.value)
  }

  /**
   * The build, whose modules' runs each also read, as a run of their own, every event log an earlier run left in the
   * module's folder, as a worker's event log reader reads a file already at its path.
   */
  def readByEachRun(build: TestCommandBuild[Unit]): TestCommandBuild[Unit] =
    new TestCommandBuild[Unit] {

      def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = build.select(moduleSelectors)

      def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = build.check(modules)

      def run(modules: Seq[RunnableModule[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
        for {
          module <- modules
          (file, eventLog) <- files(module.name)
          if Path.of(file).getFileName.toString == JvmTestModuleRun.eventLogFileName
        } EventLogs.addRunReading(consolidation, module.name, eventLog.linesIterator.toSeq)
        build.run(modules, classGlobs, consolidation)
      }

      def allowingWritesAnywhere[A](write: => A): A = build.allowingWritesAnywhere(write)
    }
}
