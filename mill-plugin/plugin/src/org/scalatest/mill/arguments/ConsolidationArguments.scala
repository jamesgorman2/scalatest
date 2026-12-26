package org.scalatest.mill.arguments

import org.scalatest.consolidation.Writer
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.output.*
import org.scalatest.mill.output.files.{FileHandles, FileResultWriter, FileWriter}

/**
 * @param haltOnFailure whether `scalatest/test` starts no further module's tests, test worker or waiting test class once it
 *                      knows of a failure
 */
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

  def validate: Either[ScalatestCommandException, Unit] =
    if (moduleSelectorArguments.isEmpty) Left(ScalatestCommandException.NoModuleSelector)
    else if (noOutput) Left(ScalatestCommandException.NoOutput)
    else Right(())

  private lazy val noOutput: Boolean = (consoleOutputArgument, fileOutputArgument) match {
    case (Some(ConsoleOutputArgument(ConsolidationReporterArgument.Noop)), None) => true
    case _ => false
  }

  /**
   * Create the writers of the console and file outputs. A file is not opened until it is first written to.
   *
   * @param stdout        write to Mill's console
   * @param workspaceRoot the directory that a relative output file path resolves against
   * @return a failure where an output file's path is not valid, or two outputs have the same file
   */
  def writers(stdout: Writer, workspaceRoot: os.Path): Either[ScalatestCommandException, (FileHandles, ProgressWriters, ResultWriters)] =
    fileOutputArgument.fold(Right(Seq.empty))(_.resolvedAgainst(workspaceRoot)).map { fileOutputs =>
      val (consoleProgressWriter, consoleResultWriter) =
        consoleOutputArgument.getOrElse(ConsoleOutputArgument.default).reporter.toWriters(stdout)
      val (files, fileProgressWriters, fileResultWriters) = fileOutputs.map { (reporter, path) =>
        val file = new FileWriter(path)
        val (progressWriter, resultWriter) = reporter.toWriters(file)
        (file, progressWriter, resultWriter.map(new FileResultWriter(file, _)))
      }.unzip3
      (
        FileHandles(files),
        ProgressWriters((consoleProgressWriter +: fileProgressWriters).flatten),
        ResultWriters(files = fileResultWriters.flatten, stdout = consoleResultWriter),
      )
    }
}
