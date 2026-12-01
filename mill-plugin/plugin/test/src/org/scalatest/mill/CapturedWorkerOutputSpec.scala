package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import mill.api.daemon.internal.TestReporter.LogLevel
import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.HumanReadableWriter
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import scala.collection.mutable

final class CapturedWorkerOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val module: ModuleName = ModuleName("core.test")

  private val chattySuite: SampleSuite = SampleSuite("ChattySuite", Seq(SampleTest("chats")))

  private def write(stream: (Array[Byte], Int) => Unit, text: String): Unit = {
    val bytes = text.getBytes(StandardCharsets.UTF_8)
    stream(bytes, bytes.length)
  }

  /**
   * The human-readable output, in colour, of the module's one run of the suite, whose worker's stdout and stderr the
   * test command captures as the worker writes them.
   */
  private def humanReadableOutputOfRun(suite: SampleSuite)(worker: OutputCapture => Unit): Seq[String] = {
    val consolidationUnderTest = new ConsolidationUnderTest
    val consolidation = consolidationUnderTest.consolidation
    val capture = new OutputCapture(StandardCharsets.UTF_8)
    consolidation.addRun(module) { feed =>
      capture.addTo(feed.add)
      worker(capture)
      capture.endStreams()
      SampleSuite.run(Seq(suite)).foreach(line => feed.add(RunEvent.decode(line)))
    }
    consolidation.end()
    val lines = mutable.Buffer.empty[String]
    consolidation.write(Vector(HumanReadableWriter(line => lines += line)))
    lines.toSeq
  }

  private def indentOf(line: String): Int = line.takeWhile(_ == ' ').length

  /** The lines under `Run 1:`, each as written. */
  private def underRunOne(lines: Seq[String]): Seq[String] = {
    val run = lines.indexWhere(line => HumanReadableLines.withoutColourOrIndent(Seq(line)) == Seq("Run 1:"))
    lines.drop(run + 1).takeWhile(line => indentOf(line) > indentOf(lines(run)))
  }

  private def writingTwoThousandLines(stream: (Array[Byte], Int) => Unit, prefix: String, start: CountDownLatch): Thread = {
    val thread = new Thread(() => {
      start.await()
      (1 to 2000).foreach { index =>
        // A pump thread hands on whatever bytes it has read, which can end part-way through a line.
        val line = s"$prefix $index\n"
        write(stream, line.take(3))
        write(stream, line.drop(3))
      }
    })
    thread.start()
    thread
  }

  Feature("A run's line holds what its worker wrote to stdout and stderr") {

    Scenario("Each stream's lines keep their order, with Mill's daemon") {
      Given("ChattySuite, whose one test writes out 1 to out 2000 to stdout and err 1 to err 2000 to stderr, alternating")
      And("Mill colours its console output")
      When("the test command runs core.test")
      val output = humanReadableOutputOfRun(chattySuite) { capture =>
        val start = new CountDownLatch(1)
        val writers = Seq(writingTwoThousandLines(capture.stdout, "out", start), writingTwoThousandLines(capture.stderr, "err", start))
        start.countDown()
        writers.foreach(_.join())
      }
      val underRunLines = HumanReadableLines.withoutColourOrIndent(underRunOne(output))

      Then("the [stdout] lines under Run 1: are out 1 to out 2000, in that order")
      underRunLines.filter(_.startsWith("[stdout] ")) shouldBe (1 to 2000).map(index => s"[stdout] out $index")

      And("the [stderr] lines under Run 1: are err 1 to err 2000, in that order")
      underRunLines.filter(_.startsWith("[stderr] ")) shouldBe (1 to 2000).map(index => s"[stderr] err $index")
    }

    Scenario("A test's line and the JVM's own line take one form") {
      Given("CalculatorSuite, in a module whose forkArgs make the worker's JVM write a line ending Using Serial to stdout")
      val jvmLine = "[0.004s][info][gc] Using Serial"
      And("Mill colours its console output")
      When("the test command runs core.test")
      val output = humanReadableOutputOfRun(SampleSuite.calculatorSuite) { capture =>
        write(capture.stdout, s"$jvmLine\n")
        write(capture.stdout, "dividing now\n")
      }
      val written = underRunOne(output).map(_.trim)

      Then("the lines under Run 1: hold [stdout] dividing now and a line [stdout] <text> whose text ends Using Serial")
      val underRunLines = HumanReadableLines.withoutColourOrIndent(underRunOne(output))
      underRunLines should contain("[stdout] dividing now")
      underRunLines.filter(line => line.startsWith("[stdout] ") && line.endsWith("Using Serial")) should have size 1

      And("each of those two lines is [stdout] followed by nothing but the line written")
      written should contain allOf ("[stdout] dividing now", s"[stdout] $jvmLine")
    }
  }

  Feature("A run's line holds the worker's output whatever the module's testLogLevel") {

    Scenario("At testLogLevel Debug, the run's line still holds the test's output, and Mill's Running Test Class line is not shown") {
      Given("CalculatorSuite, in a module whose testLogLevel is Debug, at which Mill prints Running Test Class")
      val workerLogLevel = WorkerLogLevel.clamped(LogLevel.Debug.level)
      When("the test command runs core.test")
      val console = humanReadableOutputOfRun(SampleSuite.calculatorSuite) { capture =>
        // Below Info, Mill's test reporter writes the line to the worker's stderr before the test class runs.
        if (workerLogLevel < LogLevel.Info.level) {
          write(capture.stderr, "Running Test Class samples.CalculatorSuite\n")
        }
        write(capture.stdout, "dividing now\n")
      }

      Then("the lines under Run 1: hold the test's line")
      HumanReadableLines.withoutColourOrIndent(underRunOne(console)) should contain("[stdout] dividing now")

      And("no line of the human-readable output or of the console holds Running Test Class")
      console.filter(_.contains("Running Test Class")) shouldBe empty
    }
  }
}
