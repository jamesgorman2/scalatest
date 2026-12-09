package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.CompletableFuture
import mill.api.SystemStreams
import mill.api.SystemStreamsUtils
import mill.scalatest.MillTaskOutputConsole
import mill.scalatest.RecordingPrompt
import mill.scalatest.TestCommandLog
import scala.collection.mutable

private[mill] final class TestCommandStreamsWorld extends TaskOutputDriver with JvmTestModulesDriver {

  private val millsStdout = new ByteArrayOutputStream

  private val millsStderr = new ByteArrayOutputStream

  private val millsStreams = new SystemStreams(
    new PrintStream(millsStdout, true, StandardCharsets.UTF_8),
    new PrintStream(millsStderr, true, StandardCharsets.UTF_8),
    InputStream.nullInputStream()
  )

  private val capture = new TaskOutputCapture(new MillTaskOutputConsole(new TestCommandLog(new RecordingPrompt), millsStreams))

  private val tasksOnTheSameCommandLine = mutable.Map.empty[String, CompileOnTheSameCommandLine]

  def compileOnTheSameCommandLine(module: String): Unit = tasksOnTheSameCommandLine.update(module, new CompileOnTheSameCommandLine)

  override def openConsolidationOn(module: String): Unit =
    capture.consolidationStarted(SelectedModulesConsolidation.start(Seq(jvmTestModuleOfTheBuild(module))))

  override def compilingWrites(module: String, lines: Seq[String]): Unit = {
    val compile = tasksOnTheSameCommandLine.getOrElse(module, throw new IllegalStateException(s"`$module` is not compiling on the same command line"))
    // Mill replaces `System.out` and `System.err` for its whole JVM with proxies to each thread's
    // `SystemStreams.current`, so a binding of `scalatest/test`'s own streams that replaced `System.out` would capture
    // this write.
    SystemStreamsUtils.withTopLevelSystemStreamProxy {
      TestCommand.withOwnStreamsCaptured(capture, new TaskLineText(StandardCharsets.UTF_8), millsStreams)(_ => compile.writes(lines))
    }
  }

  override def millsConsoleLines: Seq[String] = Seq(millsStdout, millsStderr).flatMap(_.toString(StandardCharsets.UTF_8).linesIterator)

  /** Runs on a thread that `scalatest/test` did not start, with Mill's streams bound, as Mill's executor runs a task. */
  private final class CompileOnTheSameCommandLine {

    private val linesToWrite = new CompletableFuture[Seq[String]]

    private val thread = new Thread(() => SystemStreamsUtils.withStreams(millsStreams)(linesToWrite.get().foreach(line => System.out.println(line))))

    thread.start()

    def writes(lines: Seq[String]): Unit = {
      linesToWrite.complete(lines)
      thread.join()
    }
  }
}
