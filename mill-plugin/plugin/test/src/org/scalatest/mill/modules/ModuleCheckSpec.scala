package org.scalatest.mill.modules

import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.matchers.should
import org.scalatest.mill.ParsedScalaTestArguments
import org.scalatest.mill.arguments.{SuiteMatcher, SuiteMatchers}
import org.scalatest.mill.modules.dependencies.{ArtifactName, LibraryVersion, Organization, ResolvedDependency}
import org.scalatest.wordspec.AnyWordSpec

final class ModuleCheckSpec extends AnyWordSpec with should.Matchers {

  private val module = ModuleName("core.test")

  private val pluginScalaTest = ResolvedDependency(Organization("com.edc"), ArtifactName("scalatest-core_3"), LibraryVersion(ConsolidatedTestResultState.scalaTestVersion))

  private val scalaLibrary = ResolvedDependency(Organization("org.scala-lang"), ArtifactName("scala3-library_3"), LibraryVersion("3.3.8"))

  private val testArguments = ParsedScalaTestArguments.of("-z", "adds")

  private def runArguments(testArgsDefault: Seq[String], runtimeDependencies: ResolvedDependency*): Either[Seq[NotTestModuleReason], Seq[String]] =
    ModuleCheck(testArgsDefault, runtimeDependencies.toSet).runArguments(module, testArguments).map(_.commandLine)

  "A module's check" when {
    "its runtime dependencies hold this fork's core at the version the consolidation library was built at" should {
      "give the test arguments and the module's own arguments that a run receives" in {
        runArguments(Seq("-l", "samples.Slow", "-oD"), scalaLibrary, pluginScalaTest) shouldBe Right(Seq("-z", "adds", "-l", "samples.Slow"))
      }
    }

    "its runtime dependencies hold this fork's core at another version" should {
      "say the module does not test with this release, giving the core it holds" in {
        val otherVersion = pluginScalaTest.copy(version = LibraryVersion(s"${ConsolidatedTestResultState.scalaTestVersion}-other"))
        runArguments(Nil, scalaLibrary, otherVersion) shouldBe
          Left(Seq(NotTestModuleReason.InvalidScalaTestVersion(module, Some(otherVersion))))
      }
    }

    "its runtime dependencies hold upstream ScalaTest's core at the version the consolidation library was built at" should {
      "say the module does not test with this release, giving the core it holds" in {
        val upstream = pluginScalaTest.copy(organization = Organization("org.scalatest"))
        runArguments(Nil, scalaLibrary, upstream) shouldBe
          Left(Seq(NotTestModuleReason.InvalidScalaTestVersion(module, Some(upstream))))
      }
    }

    "its runtime dependencies hold another of this fork's artifacts, but not its core" should {
      "say the module does not test with this release, giving no core" in {
        runArguments(Nil, scalaLibrary, pluginScalaTest.copy(name = ArtifactName("scalactic_3"))) shouldBe
          Left(Seq(NotTestModuleReason.InvalidScalaTestVersion(module, None)))
      }
    }

    "its testArgsDefault holds every flag a run receives, and there are no test arguments" should {
      val testArgsDefault = Seq(
        "-Dkey=value",
        "-n", "samples.Fast",
        "-l", "samples.Slow",
        "-P4",
        "-m", "samples.ledger",
        "-w", "samples",
        "-F", "2",
        "-T", "100",
        "-t", "adds two numbers",
        "-z", "-y",
        "-S", "42",
        "-W", "60", "30"
      )
      val argumentsOfRun = ModuleCheck(testArgsDefault, Set(pluginScalaTest)).runArguments(module, Arguments.Parsed())

      "give each with its values, except -w and -m" in {
        argumentsOfRun.map(_.commandLine) shouldBe Right(
          Seq(
            "-Dkey=value",
            "-P4",
            "-S", "42",
            "-W", "60", "30",
            "-F", "2.0",
            "-t", "adds two numbers",
            "-z", "-y",
            "-l", "samples.Slow",
            "-n", "samples.Fast",
            "-T", "100.0"
          )
        )
      }

      "choose the test classes by the -w and -m" in {
        argumentsOfRun.map(_.suiteMatchers) shouldBe
          Right(SuiteMatchers(Seq(SuiteMatcher.Wildcard("samples"), SuiteMatcher.MembersOnly("samples.ledger"))))
      }
    }

    "its testArgsDefault holds arguments ScalaTest does not recognise" should {
      "name the first such argument" in {
        runArguments(Seq("-x", "-l", "samples.Slow", "--not-a-scalatest-argument"), pluginScalaTest) shouldBe
          Left(Seq(NotTestModuleReason.UnrecognisedArgument(module, "-x")))
      }
    }

    "its testArgsDefault holds reporter, JUnit, TestNG and other arguments that a run does not receive" should {
      "withhold each with its values, keeping those a run receives" in {
        val testArgsDefault = Seq(
          "-l", "samples.Slow",
          "-eD",
          "-f", "report.txt",
          "-u", "junit",
          "-j", "samples.JUnitSuite",
          "-b", "testng.xml",
          "-R", "classes"
        )
        runArguments(testArgsDefault, pluginScalaTest) shouldBe Right(Seq("-z", "adds", "-l", "samples.Slow"))
      }

      "withhold a value that looks like a flag a run receives" in {
        runArguments(Seq("-f", "-n", "-l", "samples.Slow"), pluginScalaTest) shouldBe Right(Seq("-z", "adds", "-l", "samples.Slow"))
      }
    }

    "its testArgsDefault holds flags that ScalaTest's runner rejects under Mill" should {
      "withhold each with its values, keeping those a run receives" in {
        val testArgsDefault = Seq(
          "-l", "samples.Slow",
          "-A", "failed.txt",
          "-q", "Spec",
          "-Q",
          "-g",
          "-s", "samples.OtherSuite",
          "-i", "1"
        )
        runArguments(testArgsDefault, pluginScalaTest) shouldBe Right(Seq("-z", "adds", "-l", "samples.Slow"))
      }
    }

    "its testArgsDefault holds a -t after a -s and its -i, and there are no test arguments" should {
      "leave out the -i, and give the -t to the suite of the -s" in {
        val testArgsDefault = Seq("-z", "adds", "-s", "samples.OtherSuite", "-i", "1", "-l", "samples.Slow", "-t", "other")
        ModuleCheck(testArgsDefault, Set(pluginScalaTest)).runArguments(module, Arguments.Parsed()).map(_.commandLine) shouldBe
          Right(Seq("-z", "adds", "--suite-test", "samples.OtherSuite", "-t", "other", "-l", "samples.Slow"))
      }
    }

    "its testArgsDefault has a -z before a -s and a -t after it, and the test arguments have a suite matcher" should {
      "keep the -z and drop the -t" in {
        val testArgsDefault = Seq("-z", "adds", "-s", "samples.OtherSuite", "-t", "other")
        ModuleCheck(testArgsDefault, Set(pluginScalaTest)).runArguments(module, ParsedScalaTestArguments.of("-w", "samples")).map(_.commandLine) shouldBe
          Right(Seq("-z", "adds"))
      }
    }

    "it does not test with this release and its testArgsDefault holds an argument ScalaTest does not recognise" should {
      "give both reasons" in {
        runArguments(Seq("-x"), scalaLibrary) shouldBe
          Left(Seq(NotTestModuleReason.InvalidScalaTestVersion(module, None), NotTestModuleReason.UnrecognisedArgument(module, "-x")))
      }
    }
  }
}
