package org.scalatest.tools

import java.net.InetAddress
import java.net.ServerSocket
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should.Matchers

@OutOfProcessTest
final class LauncherEntryPointSpec extends AnyFreeSpec with Matchers with TestEventLogRuns {

  "The command-line runner's entry point, given a file of suites to run again that does not exist" - {
    "returns that not all tests passed" in {
      TemporaryEventLog.in { eventLogFile =>
        val folder = eventLogFile.getParent
        // A reporter argument, so that the run starts no graphic reporter.
        val arguments = List("-A", folder.resolve("no-such-file").toString, "-f", folder.resolve("report.txt").toString)
        runnerRun(arguments) shouldBe false
      }
    }
  }

  "A build tool's runner from the entry point, given the runner argument and remote arguments" - {
    "writes no event log" in {
      TemporaryEventLog.in { eventLogFile =>
        // Stands in for the server sbt's main runner opens for a sub-process it forks: the runner connects to it as it is constructed.
        val loopback = InetAddress.getLoopbackAddress
        val server = new ServerSocket(0, 1, loopback)
        try {
          frameworkRunner(runnerArgument(eventLogFile), List(loopback.getHostAddress, server.getLocalPort.toString)).done()
          TemporaryEventLog.namesIn(eventLogFile.getParent) shouldBe Set.empty
        } finally {
          server.close()
        }
      }
    }
  }
}
