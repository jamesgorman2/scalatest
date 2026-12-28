package org.scalatest.mill.output

import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import mill.api.Logger
import mill.api.SystemStreams
import mill.api.SystemStreamsUtils
import mill.api.Task
import mill.scalatest.NestedTaskLogger
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.consolidation.testresults.state.ModuleResultStateBuilder
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.MillsConsole
import org.scalatest.mill.SelectedModulesConsolidation
import org.scalatest.mill.modules.ModuleTasks
import org.scalatest.mill.output.tasks.TaskLabel

final class OutputCaptureSpec extends AnyFreeSpec with should.Matchers {

  private val appTest: ModuleName = ModuleName("app.test")

  private final class CaptureUnderTest(charset: Charset = StandardCharsets.UTF_8) {

    val console: MillsConsole = new MillsConsole

    private val consolidation = SelectedModulesConsolidation.start(Seq(appTest))

    val capture: OutputCapture = new OutputCapture(console.log, charset)

    def root[A](body: (ModuleTasks => Logger) => A): A = SystemStreamsUtils.withStreams(console.streams)(capture.root(consolidation)(body))

    def endConsolidation(): Unit = consolidation.end()

    def captureInARunOfAppTest(line: CapturedIO): Unit = consolidation.module(appTest).addRun(None).add(line)

    def writeCapturedToConsole(): Unit = capture.writeToConsole(consolidation.state)

    def capturedAgainstTheRoot: Seq[CapturedIO] = consolidation.state.attachments.output

    def capturedAgainstAppTest: Seq[CapturedIO] = consolidation.state.modules.filter(_.name == appTest).flatMap(_.attachments.output)
  }

  /** A consolidation that, on the root's first line, tells `addStarted`, then waits for `addMayEnd` before it takes the line. */
  private final class ConsolidationHoldingItsFirstLine(underlying: ConsolidatedTestResultStateBuilder) extends ConsolidatedTestResultStateBuilder {

    val addStarted: CountDownLatch = new CountDownLatch(1)

    val addMayEnd: CountDownLatch = new CountDownLatch(1)

    override def add(line: CapturedIO): Unit = {
      if (addStarted.getCount > 0) {
        addStarted.countDown()
        addMayEnd.await(10, TimeUnit.SECONDS)
      }
      underlying.add(line)
    }

    override def state: ConsolidatedTestResultState = underlying.state

    override def add(selector: ModuleSelector): Unit = underlying.add(selector)

    override def module(name: ModuleName): ModuleResultStateBuilder = underlying.module(name)

    override def addToModuleOrRoot(name: ModuleName, line: CapturedIO): Unit = underlying.addToModuleOrRoot(name, line)

    override def addFailure(message: String): Unit = underlying.addFailure(message)

    override def onFailure(function: () => Unit): Unit = underlying.onFailure(function)

    override def end(): Unit = underlying.end()
  }

  private def startThread(body: => Unit): Thread = {
    val thread = new Thread(() => body)
    thread.setDaemon(true)
    thread.start()
    thread
  }

  /** What is captured against the root when `root` returns, where its body ends while another thread is making `write`. */
  private def capturedOnReturnDuring(write: (ModuleTasks => Logger) => Unit): Option[Seq[CapturedIO]] = {
    val console = new MillsConsole
    val consolidation = new ConsolidationHoldingItsFirstLine(SelectedModulesConsolidation.start(Seq(appTest)))
    @volatile var capturedOnReturn = Option.empty[Seq[CapturedIO]]
    val command = startThread {
      SystemStreamsUtils.withStreams(console.streams) {
        new OutputCapture(console.log, StandardCharsets.UTF_8).root(consolidation) { capturingLogger =>
          startThread(write(capturingLogger))
          consolidation.addStarted.await(10, TimeUnit.SECONDS)
        }
      }
      capturedOnReturn = Some(consolidation.state.attachments.output)
    }
    consolidation.addStarted.await(10, TimeUnit.SECONDS) shouldBe true
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (command.getState != Thread.State.BLOCKED && capturedOnReturn.isEmpty && System.nanoTime() < deadline)
      Thread.sleep(1)
    consolidation.addMayEnd.countDown()
    command.join(10000)
    capturedOnReturn
  }

  private def captureOf(body: => Unit): CaptureUnderTest = {
    val underTest = new CaptureUnderTest
    underTest.root(_ => body)
    underTest
  }

  private def subprocessWrites(text: String): Unit = {
    val subprocessStdout = new os.SubProcess.OutputStream(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)))
    os.Inherit.out.value.processOutput(subprocessStdout).foreach(_.run())
  }

  private def withLineEnding(text: String): String = text + System.lineSeparator()

  "While its body runs, the output capture" - {
    "captures a line printed with Scala's println against the root as stdout output" in {
      captureOf(println("printed with println")).capturedAgainstTheRoot shouldBe Seq(CapturedIO.Stdout(withLineEnding("printed with println")))
    }
    "captures a line printed to Scala's Console.err against the root as stderr output" in {
      captureOf(Console.err.println("printed to Console.err")).capturedAgainstTheRoot shouldBe Seq(CapturedIO.Stderr(withLineEnding("printed to Console.err")))
    }
    "captures a line printed to SystemStreams.current's stdout against the root as stdout output" in {
      captureOf(SystemStreams.current.value.out.println("printed to stdout")).capturedAgainstTheRoot shouldBe
        Seq(CapturedIO.Stdout(withLineEnding("printed to stdout")))
    }
    "captures a line printed to SystemStreams.current's stderr against the root as stderr output" in {
      captureOf(SystemStreams.current.value.err.println("printed to stderr")).capturedAgainstTheRoot shouldBe
        Seq(CapturedIO.Stderr(withLineEnding("printed to stderr")))
    }
    "captures a subprocess's stdout line, under os.Inherit, against the root as stdout output" in {
      captureOf(subprocessWrites("written by a subprocess\n")).capturedAgainstTheRoot shouldBe Seq(CapturedIO.Stdout("written by a subprocess\n"))
    }
    // Mill reads a subprocess's output 1024 bytes at a time, and flushes the stream it writes to after each read.
    "captures a subprocess's line as one line, though Mill needs two reads to take it" in {
      val captured = captureOf(subprocessWrites("x" * 1500 + "\n")).capturedAgainstTheRoot
      captured.collect { case CapturedIO.Stdout(text) => text.length } shouldBe Seq(1501)
    }
    "decodes a line with its charset" in {
      val underTest = new CaptureUnderTest(Charset.forName("windows-1252"))
      underTest.root(_ => SystemStreams.current.value.out.write(Array[Byte]('c', 'a', 'f', 0xe9.toByte, '\n')))
      underTest.capturedAgainstTheRoot shouldBe Seq(CapturedIO.Stdout("café\n"))
    }
    "does not show a captured line on Mill's console" in {
      captureOf(println("starting 2 test workers")).console.lines shouldBe empty
    }
    "gives a logger that captures a task's line against the module whose tasks depend on the task" in {
      val underTest = new CaptureUnderTest
      val compile = Task.Anon { 1 }
      val testInputs = Task.Anon { compile() }
      underTest.root { capturingLogger =>
        val logger = capturingLogger(Map(appTest -> Seq(testInputs)))
        new NestedTaskLogger(logger, Seq("12"), TaskLabel(compile.toString)).info("[warn] unused import")
      }
      underTest.capturedAgainstAppTest shouldBe Seq(CapturedIO.Stderr("[warn] unused import\n"))
    }
    "shows a line written to its own stdout on Mill's console, and does not capture it" in {
      val underTest = new CaptureUnderTest
      underTest.root(_ => underTest.capture.stdout.println("1 of 2 suites"))
      (underTest.console.stdoutLines, underTest.capturedAgainstTheRoot) shouldBe ((Seq("1 of 2 suites"), Seq.empty))
    }
  }

  "When its body ends, the output capture" - {
    "captures each stream's last line that has no line ending" in {
      captureOf {
        print("wait")
        Console.err.print("clos")
      }.capturedAgainstTheRoot shouldBe Seq(CapturedIO.Stdout("wait"), CapturedIO.Stderr("clos"))
    }
    "returns only once every line of a write that another thread has in progress is captured" - {
      "where the thread writes to stdout" in {
        capturedOnReturnDuring(_ => Console.out.print("starting\nclosing\n")) shouldBe
          Some(Seq(CapturedIO.Stdout("starting\n"), CapturedIO.Stdout("closing\n")))
      }
      "where the thread writes to a task's logger" in {
        capturedOnReturnDuring { capturingLogger =>
          new NestedTaskLogger(capturingLogger(Map.empty), Seq("12"), TaskLabel("app.runBackground")).info("starting\nclosing")
        } shouldBe Some(Seq(CapturedIO.Stderr("starting\n"), CapturedIO.Stderr("closing\n")))
      }
    }
  }

  "When its body throws, the output capture" - {
    val failure = new IllegalStateException("scalatest/test failed")
    def printAndThrow(): Unit = {
      print("closing")
      throw failure
    }
    "lets the exception escape" in {
      the[IllegalStateException] thrownBy captureOf(printAndThrow()) shouldBe failure
    }
    "captures a last line that has no line ending" in {
      val underTest = new CaptureUnderTest
      an[IllegalStateException] should be thrownBy underTest.root(_ => printAndThrow())
      underTest.capturedAgainstTheRoot shouldBe Seq(CapturedIO.Stdout("closing"))
    }
  }

  "Asked to write what it captured to Mill's console, the output capture" - {
    "writes each line on its own stream, the modules' before the root's" in {
      val underTest = new CaptureUnderTest
      val compile = Task.Anon { 1 }
      underTest.root { capturingLogger =>
        println("resolving")
        Console.err.print("closing")
        val logger = capturingLogger(Map(appTest -> Seq(compile)))
        new NestedTaskLogger(logger, Seq("12"), TaskLabel(compile.toString)).info("[warn] unused import")
      }
      underTest.writeCapturedToConsole()
      (underTest.console.stdoutLines, underTest.console.stderrLines) shouldBe ((Seq("resolving"), Seq("[warn] unused import", "closing")))
    }
    "writes the lines of a module's runs, before the root's" in {
      val underTest = new CaptureUnderTest
      underTest.root { _ =>
        println("resolving")
        underTest.captureInARunOfAppTest(CapturedIO.Stdout("opening the database\n"))
      }
      underTest.writeCapturedToConsole()
      underTest.console.stdoutLines shouldBe Seq("opening the database", "resolving")
    }
  }

  "Once the consolidation has ended, a thread that the body started" - {
    "has each line that it writes dropped, without throwing" in {
      val underTest = new CaptureUnderTest
      val consolidationEnded = new CountDownLatch(1)
      @volatile var thrown = Option.empty[Throwable]
      val lateWriter = underTest.root { _ =>
        startThread {
          try {
            consolidationEnded.await(10, TimeUnit.SECONDS)
            Console.out.println("closing worker 1")
            Console.err.println("worker 1 was still open")
          } catch {
            case throwable: Throwable => thrown = Some(throwable)
          }
        }
      }
      underTest.endConsolidation()
      consolidationEnded.countDown()
      lateWriter.join(10000)
      lateWriter.isAlive shouldBe false
      thrown shouldBe None
      (underTest.console.lines, underTest.capturedAgainstTheRoot) shouldBe ((Seq.empty, Seq.empty))
    }
  }
}
