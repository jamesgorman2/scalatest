package mill.scalatest.proto

import java.io.PrintStream
import java.util.concurrent.ConcurrentLinkedQueue
import mill.api.Logger
import mill.scalatest.{ DelegatingLogger, DelegatingPrompt }
import scala.jdk.CollectionConverters.*
import scala.util.Try

/**
 * PROTOTYPE - throwaway. Shows a counter on the console by the route that PROTO_ROUTE names, every PROTO_PERIOD ms, while
 * `scalatest/test` evaluates, and writes a whole line through `Task.log` every second. It appends what it wrote, with the
 * time, to `markers.tsv`, `ticks.tsv` and `lines.tsv` in PROTO_OUT.
 */
final class ProgressRoute(log: Logger, raw: PrintStream, env: Map[String, String]) {

  private val route  = env.getOrElse("PROTO_ROUTE", "none")
  private val period = env.getOrElse("PROTO_PERIOD", "200").toLong
  private val out    = env.get("PROTO_OUT").map(p => os.Path(p.replace('\\', '/')))
  private val tasks  = new ConcurrentLinkedQueue[Logger]

  @volatile private var summary    = ""
  @volatile private var millHeader = ""
  @volatile private var running    = false

  private val ownKey: Seq[String] = if (route == "own-line") Nil else log.logKey

  private def record(file: String, text: String): Unit =
    out.foreach(dir => os.write.append(dir / file, s"${ System.currentTimeMillis() }\t$text\n", createFolders = true))

  def registerTask(taskLog: Logger): Unit = tasks.add(taskLog)

  /** The logger that the nested evaluations get. */
  def wrap(log: Logger): Logger =
    route match {
      case "line-keep" | "own-line" | "header" | "raw-paused" => new Wrapped(log)
      case _ => log
    }

  private final class Wrapped(log: Logger) extends DelegatingLogger(log) {
    override private[mill] val prompt: Logger.Prompt = new DelegatingPrompt(log.prompt) {
      override private[mill] def clearPromptStatuses(): Unit = {
        super.clearPromptStatuses()
        if (route == "line-keep" || route == "own-line") addLine()
      }
      override private[mill] def setPromptHeaderPrefix(s: String): Unit =
        if (route == "header") { millHeader = s; showHeader() } else super.setPromptHeaderPrefix(s)
      override private[mill] def withPromptUnpaused[T](t: => T): T =
        if (route == "raw-paused") t else super.withPromptUnpaused(t)
    }
  }

  private def addLine(): Unit = {
    log.prompt.setPromptLine(ownKey, "", if (route == "own-line") "" else log.message)
    log.prompt.setPromptDetail(ownKey, summary)
  }

  private def showHeader(): Unit = log.prompt.setPromptHeaderPrefix(s"$summary | $millHeader")

  private def show(): Unit =
    route match {
      case "ticker" | "line-keep" => log.ticker(summary)
      case "own-line" => log.prompt.setPromptDetail(ownKey, summary)
      case "header" => showHeader()
      case "nested" => tasks.asScala.foreach(_.ticker(summary))
      case "log-cr" => log.streams.out.print(s"$summary\r")
      case "raw-live" | "raw-paused" => raw.print(s"\r$summary\u001b[K\r"); raw.flush()
      // To separate a missing flush from a missing escape sequence.
      case "raw-noesc" => raw.print(s"\r$summary\r"); raw.flush()
      case "raw-noflush" => raw.print(s"\r$summary\u001b[K\r")
      case _ => ()
    }

  def around[A](body: => A): A = {
    record("markers.tsv", "start")
    record("terminal.tsv", Terminal.describe(log))
    if (route == "own-line") addLine()
    running = true
    val thread = new Thread(() => {
      var n = 0
      var lines = 0
      var nextLine = System.currentTimeMillis() + 1000
      while (running) {
        n += 1
        summary = f"NTS#$n%04d Suites: 2 of 6 completed. Tests: $n of 72 run: succeeded $n, failed 0"
        show()
        record("ticks.tsv", n.toString)
        if (env.contains("PROTO_LINES") && System.currentTimeMillis() >= nextLine) {
          lines += 1
          nextLine += 1000
          log.streams.out.println(f"NTL $lines%04d a whole line through Task.log")
          record("lines.tsv", f"NTL $lines%04d a whole line through Task.log")
        }
        Thread.sleep(period)
      }
    }, "proto-progress")
    thread.setDaemon(true)
    thread.start()
    try body
    finally {
      running = false
      thread.join()
      if (route.startsWith("raw-")) { raw.print("\r\u001b[K"); raw.flush() }
      record("markers.tsv", "end")
    }
  }
}

/** PROTOTYPE - throwaway. What code inside Mill's process can see of the user's terminal. */
object Terminal {

  def describe(log: Logger): String = {
    val promptLogger = find(log)
    val dimensions = promptLogger.map(p => Try(declaredField(p, "termDimensions")).fold(_.toString, _.toString))
    val interactive = promptLogger.map(p => Try(p.getClass.getMethod("isInteractive").invoke(p)).fold(_.toString, _.toString))
    s"promptLogger=${ promptLogger.map(_.getClass.getName) } interactive=$interactive termDimensions=$dimensions " +
      s"enableTicker=${ log.prompt.enableTicker } colored=${ log.prompt.colored } System.console=${ System.console() } " +
      s"daemonHasConsole=${ mill.constants.Util.hasConsole() }"
  }

  private def declaredField(owner: AnyRef, name: String): AnyRef = {
    val field = owner.getClass.getDeclaredFields.find(f => f.getName == name || f.getName.endsWith(s"$$$name")).get
    field.setAccessible(true)
    field.get(owner)
  }

  private def find(log: AnyRef): Option[AnyRef] =
    if (log.getClass.getName == "mill.internal.PromptLogger") Some(log)
    else Seq("logger1", "logger0").flatMap(m => Try(log.getClass.getMethod(m).invoke(log)).toOption).headOption.flatMap(find)
}
