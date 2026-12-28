package org.scalatest.mill.modules

import coursier.core.{Configuration, Resolution, VariantSelector}
import mill.api.{BuildCtx, Result, Task}
import mill.javalib.{BoundDep, JavaModule}
import mill.scalajslib.ScalaJSModule
import mill.scalanativelib.ScalaNativeModule
import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.mill.arguments.{HaltOnFailure, RunArguments}
import org.scalatest.mill.modules.dependencies.{ArtifactName, LibraryVersion, Organization, ResolvedDependency}
import org.scalatest.mill.output.ProgressWriters
import org.scalatest.mill.workers.{HaltOnFirstFailure, JvmTestModuleInputs, JvmTestModuleRunner}

private[mill] type ScalaTestModule = mill.javalib.TestModule & JavaModule

private[mill] trait SelectedModule {

  def name: ModuleName

  /** Whether the module runs on the JVM, not on Scala.js or Scala Native. */
  def isJvm: Boolean

  /** Check the module. Give it ready to run, or the reasons it is not a test module. */
  def check: Task[Either[Seq[NotTestModuleReason], RunnableModule]]

  /** The module's own tasks. Their output, and that of the tasks upstream of them, is the module's. */
  def tasks: Seq[Task[?]]
}

private[mill] object SelectedModule {

  /**
   * The settings that all the selected modules of one `scalatest/test` share.
   *
   * @param moduleTestOutputRoot the folder that contains a subfolder for each module's test workers
   */
  final case class Settings(
    testArguments:         Arguments.Parsed,
    progressWriters:       ProgressWriters,
    moduleTestOutputRoot:  os.Path,
    filesystemIgnoresCase: Boolean,
    haltOnFailure:         HaltOnFailure,
  )

  final class Impl(module: ScalaTestModule, settings: Settings) extends SelectedModule {

    val name: ModuleName = ModuleName(module.moduleSegments.render)

    val isJvm: Boolean = !module.isInstanceOf[ScalaJSModule] && !module.isInstanceOf[ScalaNativeModule]

    // Mill names an anonymous task by its identity, so each task is built once and every evaluation uses the same one.

    // Resolving does not evaluate a compile, so that a module's tests do not wait on another module's compile.
    // `resolution` does not fetch an artefact, unlike the `classpath` that `resolvedRunMvnDeps` calls. It also does not
    // take any of the runtime resolution parameters, so the root dependency names the runtime configuration itself.
    lazy val check: Task[Either[Seq[NotTestModuleReason], RunnableModule]] =
      Task.Anon {
        val runtimeDependency =
          BoundDep(module.coursierDependencyTask().copy(variantSelector = VariantSelector.ConfigurationBased(Configuration.runtime)), force = false)
        ModuleCheck(module.testArgsDefault(), resolvedDependencies(module.millResolver().resolution(Seq(runtimeDependency))))
          .runArguments(name, settings.testArguments)
          .map(new Runnable(_))
      }

    private lazy val inputs: Task[JvmTestModuleInputs] = JvmTestModuleInputs.task(module)

    lazy val tasks: Seq[Task[?]] = Seq(check, inputs)

    private final class Runnable(runArguments: RunArguments) extends RunnableModule {

      def name: ModuleName = Impl.this.name

      def tasks: Seq[Task[?]] = Impl.this.tasks

      val moduleDirectory: os.Path = settings.moduleTestOutputRoot / os.SubPath(name.value)

      def testRun(consolidation: ConsolidatedTestResultStateBuilder, haltOnFirstFailure: HaltOnFirstFailure): Task[Unit] =
        Task.Anon {
          val moduleInputs = inputs()
          val ctx = Task.ctx()
          // Mill's filesystem checker does not let an anonymous task write to the module directory.
          BuildCtx.withFilesystemCheckerDisabled {
            os.makeDir.all(moduleDirectory)
            JvmTestModuleRunner
              .from(
                moduleName = name,
                consolidation = consolidation,
                inputs = moduleInputs,
                runArguments = runArguments,
                moduleDirectory = moduleDirectory,
                filesystemIgnoresCase = settings.filesystemIgnoresCase,
                haltOnFailure = settings.haltOnFailure,
                haltOnFirstFailure = haltOnFirstFailure,
                taskCtx = ctx,
              )
              .run()
            finishTestRun(name, consolidation, settings.progressWriters)
          }
        }
    }
  }

  /**
   * Writes the progress output, then returns the result of the task that runs the module's tests, which is a failure if
   * the module failed. Call this after the module has ended.
   */
  def finishTestRun(module: ModuleName, consolidation: ConsolidatedTestResultStateBuilder, progressWriters: ProgressWriters): Result[Unit] = {
    progressWriters.write(consolidation.state)
    if (consolidation.state.moduleNamed(module).exists(_.failed))
      Result.Failure(s"the tests of ${module.displayName} failed")
    else
      Result.Success(())
  }

  private def resolvedDependencies(resolution: Resolution): Set[ResolvedDependency] =
    resolution.retainedVersions.map { case (library, version) =>
      ResolvedDependency(Organization(library.organization.value), ArtifactName(library.name.value), LibraryVersion(version.repr))
    }.toSet
}
