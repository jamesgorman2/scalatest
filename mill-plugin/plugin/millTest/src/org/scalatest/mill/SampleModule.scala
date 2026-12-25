package org.scalatest.mill

import coursier.core.Repository
import coursier.maven.MavenRepository
import mill.api.ModuleRef
import mill.api.PathRef
import mill.api.Task
import mill.api.Task.Simple as T
import mill.javalib.Dep
import mill.javalib.JavaModule
import mill.javalib.JvmWorkerModule
import mill.javalib.TestModule
import mill.javalib.api.CompilationResult
import org.scalatest.mill.modules.dependencies.ResolvedDependency.pluginScalaTestVersion

/** A module that compiles without a compiler, and resolves its dependencies without the network. */
private[mill] trait SampleModule extends JavaModule {

  override def jvmWorker: ModuleRef[JvmWorkerModule] = ModuleRef(SampleJvmWorker)

  override def repositoriesTask: Task[Seq[Repository]] = Task.Anon { Seq(MavenRepository(SampleRepository.uriIn(Task.ctx().workspace))) }

  // The sample repository holds the description of each library, without its jar.
  override def resolvedRunMvnDeps: T[Seq[PathRef]] = Task { Seq.empty[PathRef] }

  override def compile: T[CompilationResult] = Task {
    os.makeDir.all(Task.dest / "classes")
    CompilationResult(Task.dest / "zinc", PathRef(Task.dest / "classes"))
  }

  /** The tests of this module, whose `suites` run in test workers. Its other settings are Mill's own, except as given here. */
  trait SampleTests extends SampleModule, JavaTests, TestModule.ScalaTest {

    /** The suites of this module. A build can change them between two commands. */
    def suites: Seq[SampleSuite] = Nil

    /**
     * The message of the exception that Mill's test discovery throws when `scalatest/test` calls it, or `None` where
     * discovery succeeds. Mill's own `discoveredTestClasses` task succeeds either way.
     */
    def discoveryFailure: Option[String] = None

    /** Makes Mill compile again once what `compile` writes has changed. */
    def compiledDataHash: T[Int] = Task.Input { (suites, discoveryFailure).hashCode }

    override def compile: T[CompilationResult] = Task {
      compiledDataHash()
      val classes = Task.dest / "classes"
      os.makeDir.all(classes)
      suites.foreach(_.writeTo(classes))
      discoveryFailure.foreach(SampleDiscoveryFailure.writeTo(classes, _))
      CompilationResult(Task.dest / "zinc", PathRef(classes))
    }

    override def mvnDeps: T[Seq[Dep]] = Task {
      Seq(Dep.parse(s"${ pluginScalaTestVersion.organization.value }:${ pluginScalaTestVersion.name.value }:${ pluginScalaTestVersion.version.value }"))
    }

    // One worker for each fork group, so that a test does not depend on which worker claims a class.
    override def testParallelism: T[Boolean] = Task { false }

    // They shorten the start of a worker's process.
    override def forkArgs: T[Seq[String]] = Task { Seq("-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC") }

    // On Windows, Mill's arguments file leaves a jar in the temporary folder for each worker.
    override def testUseArgsFile: T[Boolean] = Task { false }

    override def allForkEnv: T[Map[String, String]] = Task {
      super.allForkEnv() + (SampleBuild.workspaceVariable -> Task.ctx().workspace.toString)
    }
  }
}

private object SampleRepository {

  private def folderIn(workspace: os.Path): os.Path = workspace / "repository"

  def uriIn(workspace: os.Path): String = folderIn(workspace).toNIO.toUri.toString.stripSuffix("/")

  /** Write a repository that holds only this fork's core. */
  def writeTo(workspace: os.Path): Unit = {
    val organization = pluginScalaTestVersion.organization.value
    val name = pluginScalaTestVersion.name.value
    val version = pluginScalaTestVersion.version.value
    os.write(
      folderIn(workspace) / organization.split('.').toSeq / name / version / s"$name-$version.pom",
      s"<project><modelVersion>4.0.0</modelVersion><groupId>$organization</groupId><artifactId>$name</artifactId><version>$version</version></project>",
      createFolders = true
    )
  }
}
