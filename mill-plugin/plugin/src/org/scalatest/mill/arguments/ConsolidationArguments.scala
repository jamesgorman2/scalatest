package org.scalatest.mill.arguments

import org.scalatest.consolidation.Writer
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.output.*
import org.scalatest.mill.output.files.{FileHandles, FileOutput, FileWriter}

import java.io.BufferedWriter
import scala.concurrent.duration.{DurationInt, FiniteDuration}

private[mill] final case class ConsolidationArguments(
  consoleOutputArgument:   Option[ConsoleOutputArgument] = None,
  fileOutputArgument:      Option[FileOutputArgument] = None,
  moduleSelectorArguments: Seq[ModuleSelectorArgument] = Seq.empty,
  haltOnFailure:           HaltOnFailure = false,
) {

  def withConsoleOutput(reporter: ConsolidationReporterArgument): Either[ScalatestCommandException, ConsolidationArguments] =
    consoleOutputArgument
      .map(_ => Left(ScalatestCommandException.DuplicateConsoleOutput))
      .getOrElse(Right(copy(consoleOutputArgument = Some(ConsoleOutputArgument(reporter)))))

  def withFileOutput(reporter: ConsolidationReporterArgument, path: os.FilePath): ConsolidationArguments =
    copy(fileOutputArgument = Some(fileOutputArgument.fold(FileOutputArgument(Seq((reporter, path))))(_.append(reporter, path))))

  def withModuleSelectors(selectors: Seq[ModuleSelectorArgument]): ConsolidationArguments =
    copy(moduleSelectorArguments = moduleSelectorArguments ++ selectors)

  def withHaltOnFailure: ConsolidationArguments = copy(haltOnFailure = true)

  def validate: Either[ScalatestCommandException, Unit] =
    if (moduleSelectorArguments.isEmpty) Left(ScalatestCommandException.NoModuleSelector)
    else if (noOutput) Left(ScalatestCommandException.NoOutput)
    else Right(())

  private lazy val noOutput: Boolean = (consoleOutputArgument, fileOutputArgument) match {
    case (Some(ConsoleOutputArgument(ConsolidationReporterArgument.Noop)), None) => true
    case _ => false
  }

  /**
   * Create the writers of the console and file outputs. This does not create or open any file. An `-f` with terse progress
   * throws.
   *
   * @param stdout        write to Mill's console
   * @param progressLine  the line of Mill's prompt that progress output updates, if the console can redraw it
   * @param workspaceRoot the directory that a relative output file path resolves against
   * @param tickScheduler gives progress output the time, and runs its ticks
   * @param openFile      create and open a new file at the path
   * @return a failure where an output file's path is not valid, or two outputs have the same file
   */
  def writers(
    stdout:        Writer,
    progressLine:  Option[ProgressLine],
    workspaceRoot: os.Path,
    tickScheduler: TickScheduler,
    openFile:      os.Path => BufferedWriter,
  ): Either[ScalatestCommandException, (FileHandles, ProgressOutput, ResultWriters)] =
    fileOutputArgument.fold(Right(Seq.empty))(_.resolvedAgainst(workspaceRoot)).map { fileOutputs =>
      val (consoleProgressWriter, consoleResultWriter) =
        consoleOutputArgument
          .getOrElse(ConsoleOutputArgument.default)
          .reporter
          .toWriters(stdout, progressLine, ConsolidationArguments.consoleInterval, () => tickScheduler.now)
      val files = fileOutputs.map { (reporter, path) =>
        val fileWriter = new FileWriter(path, openFile)
        val (progressWriter, resultWriter) =
          reporter.toWriters(fileWriter, progressLine = None, ConsolidationArguments.fileInterval, () => tickScheduler.now)
        new FileOutput(fileWriter, progressWriter, resultWriter)
      }
      (
        FileHandles(files),
        new ProgressOutput(files, otherWriters = consoleProgressWriter.toSeq, progressLine, tickScheduler),
        ResultWriters(files, stdout = consoleResultWriter),
      )
    }
}

private[mill] object ConsolidationArguments {

  private val consoleInterval: FiniteDuration = 10.seconds

  private val fileInterval: FiniteDuration = 1.second
}
