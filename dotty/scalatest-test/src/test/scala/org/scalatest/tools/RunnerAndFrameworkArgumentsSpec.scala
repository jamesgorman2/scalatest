package org.scalatest.tools

import java.nio.file.Files
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class RunnerAndFrameworkArgumentsSpec extends AnyWordSpec with Matchers {

  private val haltOnFailureNotSupported =
    "--worker-halt-on-failure is supported only in a run that writes a test event log (--test-event-log)."

  private def olderFrameworkRejection(arguments: String*): String =
    the[IllegalArgumentException].thrownBy(
      new ScalaTestFramework().RunConfig.getConfigurations(arguments.toArray, Array.empty, _ => (), getClass.getClassLoader)
    ).getMessage

  private def frameworkRunner(arguments: String*): sbt.testing.Runner =
    new Framework().runner(arguments.toArray, Array.empty, getClass.getClassLoader)

  private def frameworkRejection(arguments: String*): String =
    the[IllegalArgumentException].thrownBy(frameworkRunner(arguments*)).getMessage

  "The command-line runner" when {

    "given null arguments" should {
      "reject them" in {
        the[IllegalArgumentException].thrownBy(Runner.run(null)).getMessage shouldBe "args was null."
      }
    }

    "given an unrecognised argument that begins with a flag the runner parses" should {
      "reject it with an exception" in {
        the[IllegalArgumentException].thrownBy(Runner.run(Array("-sx", "my.Spec"))).getMessage shouldBe
          "Argument unrecognized by ScalaTest's Runner: -sx"
      }
    }
  }

  "The runner of the older sbt test interface" when {

    "given a test of one suite" should {
      "reject it as unrecognised" in {
        olderFrameworkRejection("--suite-test", "my.Spec", "-t", "a test") shouldBe
          "Argument unrecognized by ScalaTest's Runner: --suite-test"
      }
    }

    "given the flag to halt on failure" should {
      "reject the argument as unrecognised" in {
        olderFrameworkRejection("--worker-halt-on-failure") shouldBe
          "Argument unrecognized by ScalaTest's Runner: --worker-halt-on-failure"
      }
    }
  }

  "A build tool's runner" when {

    "given a test selector whose value begins with a dash" should {
      "accept it" in {
        frameworkRunner("-t", "-x", "-z", "-y").done()
      }
    }

    "given the standard output and standard error reporters twice each" should {
      "accept them, reading only the first of each" in {
        frameworkRunner("-oD", "-oZ", "-eW", "-eq").done()
      }
    }

    "given the graphic reporter and the test event log" should {
      "reject the graphic reporter as unsupported" in {
        frameworkRejection("-g", "--test-event-log", "events.log") shouldBe
          "Graphic reporter -g is not supported when running ScalaTest from sbt."
      }
    }

    "given the flag to halt on failure without a test event log" should {
      "reject the flag and say that it needs a test event log" in {
        frameworkRejection("--worker-halt-on-failure") shouldBe haltOnFailureNotSupported
      }
    }

    "given the flag to halt on failure in a sub-process, which does not write the test event log" should {
      "reject the flag and say that it needs a test event log" in {
        the[IllegalArgumentException].thrownBy(
          new Framework().runner(
            Array("--test-event-log", "events.log", "--worker-halt-on-failure"),
            Array("localhost", "5005"),
            getClass.getClassLoader
          )
        ).getMessage shouldBe haltOnFailureNotSupported
      }
    }

    "given a nested suite" should {
      "reject it as unsupported" in {
        frameworkRejection("-i", "1") shouldBe
          "Specifying a suite (-s <suite>) or nested suite (-i <nested suite>) is not supported when running ScalaTest from sbt; Please use sbt's test-only instead."
      }
    }

    "given the suffix of specs and suites" should {
      "reject it as unsupported" in {
        frameworkRejection("-Q") shouldBe
          "Discovery suffixes (-q) is not supported when running ScalaTest from sbt; Please use sbt's test-only or test filter instead."
      }
    }

    "given the parallel run argument with characters that are neither S, C nor a thread count" should {
      "reject it as giving no thread count" in {
        frameworkRejection("-Pmany") shouldBe
          "-P without specifying <numthreads> is not supported when running ScalaTest from sbt, please use sbt parallel configuration instead."
      }
    }

    "given a suite with no test" should {
      "reject it" in {
        frameworkRejection("--suite-test", "my.Spec") shouldBe "argument --suite-test my.Spec must be followed by -t or -z"
      }
    }

    "given an unrecognised argument" should {
      "reject it" in {
        frameworkRejection("-x") shouldBe "Argument unrecognized by ScalaTest's Runner: -x"
      }
    }

    "given a flag the command-line runner rejects as deprecated" should {
      "reject it as unrecognised" in {
        frameworkRejection("-c") shouldBe "Argument unrecognized by ScalaTest's Runner: -c"
      }
    }

    "given the JUnit XML reporter with a directory that does not exist" should {
      "create the directory" in {
        val folder = Files.createTempDirectory("junit-xml")
        val directory = folder.resolve("nested").resolve("reports")
        try {
          frameworkRunner("-u", directory.toString).done()
          Files.isDirectory(directory) shouldBe true
        } finally {
          Files.deleteIfExists(directory)
          Files.deleteIfExists(directory.getParent)
          Files.deleteIfExists(folder)
        }
      }
    }

    "given the JUnit XML reporter with a directory inside a file" should {
      "reject it" in {
        val file = Files.createTempFile("junit-xml", ".txt")
        val directory = file.resolve("reports")
        try {
          frameworkRejection("-u", directory.toString) shouldBe "Unable to create directory: " + directory.toFile.getAbsolutePath
        } finally {
          Files.deleteIfExists(file)
        }
      }
    }
  }
}
