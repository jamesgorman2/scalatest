package org.scalatest.mill

import mill.api.PathRef
import mill.testkit.IntegrationTester
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.MillCoexistence

@MillCoexistence
final class HeaderPluginSpec extends AnyFreeSpec with should.Matchers with SharedFixtureBuilds {

  private def classpath(result: IntegrationTester.EvalResult): Seq[Seq[String]] = {
    withClue(result.debugString) {
      result.isSuccess shouldBe true
    }
    upickle.default.read[Seq[PathRef]](result.out).map(_.path.segments.toSeq)
  }

  private def publishedArtifact(group: String, artifact: String): Seq[String] => Boolean = { segments =>
    val artifactFolder = segments.indexOfSlice(Seq(artifact, IntegrationEnvironment.pluginVersion))
    val groupFolders = segments.take(artifactFolder)
    // An Ivy repository names the group in one folder; a Maven repository, one folder per part.
    artifactFolder > 0 && (groupFolders.endsWith(Seq(group)) || groupFolders.endsWith(group.split('.').toSeq))
  }

  private def hasThePluginLineAsItsWholeHeader(fixture: FixtureName): Unit =
    "has that line, naming the plugin's own version, as its whole header" in {
      val header = os.read.lines(IntegrationEnvironment.fixture(fixture) / "build.mill").takeWhile(_.startsWith("//|"))
      header shouldBe Seq(IntegrationEnvironment.pluginHeaderLine)
    }

  "A build whose header adds the plugin by one line" - {
    "with a test module on Scala 3.3" - {
      val fixture = FixtureName.onScala("3.3")
      val sharedBuild = sharedFixtureBuild(fixture, WorkspaceReset.fixtureFiles(os.sub / "core"))(_ => ())

      hasThePluginLineAsItsWholeHeader(fixture)

      "loads with the plugin, scalatest-core and the consolidation library on its meta-build's classpath" in {
        sharedBuild.use { build =>
          val entries = classpath(build.eval(Seq("--meta-level", "1", "show", "compileClasspath")))
          entries.exists(publishedArtifact("com.edc", "scalatest-mill_mill1_3")) shouldBe true
          entries.exists(publishedArtifact("com.edc", "scalatest-core_3")) shouldBe true
          entries.exists(publishedArtifact("com.edc", "scalatest-consolidation_3")) shouldBe true
        }
      }

      "resolves core.test's scalatest and scalactic from the fork" in {
        sharedBuild.use { build =>
          val entries = classpath(build.eval(Seq("show", "core.test.compileClasspath")))
          val scalatestJars = entries.filter(entry => entry.last.startsWith("scalatest") || entry.last.startsWith("scalactic"))
          entries.exists(publishedArtifact("com.edc", "scalatest_3")) shouldBe true
          all(scalatestJars) should contain("com.edc")
        }
      }
    }

    "with a test module on Scala 3.9" - {
      hasThePluginLineAsItsWholeHeader(FixtureName.onScala("3.9"))
    }
  }
}
