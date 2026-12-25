package org.scalatest.mill

import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/** An evaluation of `scalatest/test` over a build held in memory, and the tasks that write while it runs. */
private[mill] final class TaskOutputWorld extends JvmTestModulesDriver with ScalatestTestDriver with MillsConsoleDriver {

  import InMemoryTask.*
  import TaskOutputWorld.*

  private val tasks = new InMemoryTaskGraph

  private val promptKeys = mutable.Map.empty[InMemoryTask, Seq[String]]

  private val compilesOnTheSameCommandLine = mutable.Map.empty[String, CompileOnTheSameCommandLine]

  private var evaluation: Option[EvaluationOfScalatestTest] = None

  def addModuleDependency(dependents: Seq[String], dependency: String): Unit = {
    require(evaluation.isEmpty, "a module dependency must be added before scalatest/test runs")
    tasks.addModuleDependency(dependents.map(ModuleName(_)), ModuleName(dependency))
  }

  override def startScalatestTestOn(modules: Seq[String]): Unit = startScalatestTestOn(modules, debugOutput = false)

  def startScalatestTestOn(modules: Seq[String], debugOutput: Boolean): Unit = {
    require(evaluation.isEmpty, "scalatest/test is already running")
    evaluation = Some(new EvaluationOfScalatestTest(modules.map(jvmTestModuleOfTheBuild), tasks, debugOutput))
  }

  def openConsolidationOn(module: String): Unit = startScalatestTestOn(Seq(module))

  def endConsolidationOn(module: String): Unit = {
    openConsolidationOn(module)
    startedEvaluation.endConsolidation()
  }

  def compileOnTheSameCommandLine(module: String): Unit = compilesOnTheSameCommandLine.update(module, new CompileOnTheSameCommandLine)

  /** Mill prefixes each line that compiling `module` writes with `prefix`, such as `12] `. The prefix without `] ` is the compile's prompt key. */
  def millPrefixesEachLineThatCompilingWrites(module: String, prefix: String): Unit =
    promptKeys.update(Compile(ModuleName(module)), prefix.stripSuffix("] ").split('-').toSeq)

  def compilingWrites(module: String, lines: Seq[String]): Unit =
    compilesOnTheSameCommandLine.get(module) match {
      case Some(compile) => startedEvaluation.compileOnTheSameCommandLineWrites(compile, lines)
      case None => writesInTheRun(Compile(ModuleName(module)))(_.info(lines.mkString("\n")))
    }

  def compilingLogsTheWarningInYellow(module: String, tag: String, message: String): Unit = compilingWrites(module, Seq(s"[$yellow$tag$reset] $message"))

  def compilingWritesTheDebugLine(module: String, line: String): Unit = writesInTheRun(Compile(ModuleName(module)))(_.debug(line))

  def compilingFails(module: String): Unit = writesInTheRun(Compile(ModuleName(module)))(_.taskFailed())

  def checkingWrites(module: String, line: String): Unit = {
    val check = Check(ModuleName(module))
    startedEvaluation.taskOfTheCheckWrites(check, promptKeyOf(check))(_.info(line))
  }

  def millsTestRunnerWritesOutsideAnyRun(module: String, line: String): Unit = writesInTheRun(Run(ModuleName(module)))(_.info(line))

  def scalatestTestWrites(line: String): Unit = startedEvaluation.ownTaskWrites(line)

  override def millsConsoleLines: Seq[String] = startedEvaluation.millsConsoleLines

  def linesCapturedAgainst(module: String): Seq[String] = startedEvaluation.linesCapturedAgainst(ModuleName(module)).map(textOf)

  def stderrLinesCapturedAgainst(module: String): Seq[String] =
    startedEvaluation.linesCapturedAgainst(ModuleName(module)).collect { case line: CapturedIO.Stderr => textOf(line) }

  def linesCapturedAgainstTheRoot: Seq[String] = startedEvaluation.linesCapturedAgainstTheRoot.map(textOf)

  private def startedEvaluation: EvaluationOfScalatestTest = evaluation.getOrElse(throw new IllegalStateException("scalatest/test is not running"))

  private def writesInTheRun(task: InMemoryTask)(write: mill.scalatest.NestedTaskLogger => Unit): Unit =
    startedEvaluation.taskOfTheRunWrites(task, promptKeyOf(task))(write)

  private def promptKeyOf(task: InMemoryTask): Seq[String] = promptKeys.getOrElseUpdate(task, Seq("1", (promptKeys.size + 1).toString))
}

private object TaskOutputWorld {

  private val yellow: String = "\u001b[33m"

  private val reset: String = "\u001b[0m"

  /** The line's text without its line ending. */
  private def textOf(line: CapturedIO): String =
    line match {
      case CapturedIO.Stdout(text) => text.stripLineEnd
      case CapturedIO.Stderr(text) => text.stripLineEnd
    }
}
