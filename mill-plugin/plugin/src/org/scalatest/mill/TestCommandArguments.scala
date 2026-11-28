package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.ScalaTestArgument

/**
 * @param stdout the characters of the `-o`, or, where none is given, those of `-oHP`
 * @param outputFiles each `-f`, in the order given
 */
private[mill] final case class TestCommandArguments(
    moduleSelectors: Seq[ModuleSelectorArgument],
    stdout: OutputCharacters,
    outputFiles: Seq[OutputFile],
    classGlobs: Seq[ClassGlob],
    frameworkArguments: Seq[ScalaTestArgument.Flagged]
) {

  def jsonOutputPath: Option[Path] = outputFiles.find(_.characters.writesJsonOutput).map(_.path)
}

private[mill] object TestCommandArguments {

  val jsonOutputArgument: String = "-fJ"

  val separator: String = "--"

  val withoutStdoutArgument: OutputCharacters = OutputCharacters(Set(OutputLetter.HumanReadable, OutputLetter.Progress))

  private val noArguments: TestCommandArguments =
    TestCommandArguments(Vector.empty, withoutStdoutArgument, outputFiles = Vector.empty, classGlobs = Nil, frameworkArguments = Nil)

  def parse(arguments: Seq[String], workspaceRoot: Path): Either[TestCommandFailure, TestCommandArguments] = {
    val (ownArguments, fromFirstSeparator) = arguments.span(_ != separator)
    val (classGlobs, fromSecondSeparator) = fromFirstSeparator.drop(1).span(_ != separator)
    for {
      parsed <- parseFrom(ownArguments.toList, noArguments, stdoutGiven = false, workspaceRoot)
      frameworkArguments <- FrameworkArguments.parse(fromSecondSeparator.drop(1))
    } yield parsed.copy(classGlobs = classGlobs.map(ClassGlob(_)), frameworkArguments = frameworkArguments)
  }

  private def parseFrom(
      arguments: List[String],
      parsed: TestCommandArguments,
      stdoutGiven: Boolean,
      workspaceRoot: Path
  ): Either[TestCommandFailure, TestCommandArguments] =
    arguments match {
      case Nil =>
        Right(parsed)
      case OutputArgumentKind.Stdout(characters) :: rest if !stdoutGiven =>
        parseFrom(rest, parsed.copy(stdout = characters), stdoutGiven = true, workspaceRoot)
      case (argument @ OutputArgumentKind.File(characters)) :: afterArgument =>
        withOutputFile(argument, characters, afterArgument, parsed, workspaceRoot).flatMap { (withFile, rest) =>
          parseFrom(rest, withFile, stdoutGiven, workspaceRoot)
        }
      case argument :: _ if AllowedFlag.isHeldBy(argument) =>
        Left(TestCommandFailure.FrameworkArgumentAmongOwnArguments(argument))
      case argument :: _ if argument.startsWith("-") =>
        Left(TestCommandFailure.UnexpectedArgument(argument))
      case moduleSelector :: rest =>
        parseFrom(rest, parsed.copy(moduleSelectors = parsed.moduleSelectors :+ ModuleSelectorArgument(moduleSelector)), stdoutGiven, workspaceRoot)
    }

  private def withOutputFile(
      argument: String,
      characters: OutputCharacters,
      afterArgument: List[String],
      parsed: TestCommandArguments,
      workspaceRoot: Path
  ): Either[TestCommandFailure, (TestCommandArguments, List[String])] =
    afterArgument match {
      // The test command writes at most one JSON output file.
      case _ if characters.writesJsonOutput && parsed.jsonOutputPath.isDefined =>
        Left(TestCommandFailure.UnexpectedArgument(argument))
      case Nil =>
        Left(TestCommandFailure.OutputPathMissing(argument))
      case path :: _ if AllowedFlag.isHeldBy(path) =>
        Left(TestCommandFailure.FrameworkArgumentAmongOwnArguments(path))
      case path :: rest =>
        val outputFile = OutputFile(argument, characters, workspaceRoot.resolve(path).normalize())
        parsed.outputFiles.find(_.path == outputFile.path) match {
          case Some(earlier) => Left(TestCommandFailure.OutputFilesNamingOneFile(earlier.argument, argument, outputFile.path))
          case None => Right((parsed.copy(outputFiles = parsed.outputFiles :+ outputFile), rest))
        }
    }
}
