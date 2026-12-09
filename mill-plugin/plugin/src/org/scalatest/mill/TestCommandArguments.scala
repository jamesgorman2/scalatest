package org.scalatest.mill

import java.nio.file.InvalidPathException
import java.nio.file.Path
import org.scalatest.consolidation.ScalaTestArgument

/** @param stdoutCharacters the characters of the `-o`, or, where an `-o` is not given, those of `-oHP` */
private[mill] final case class TestCommandArguments(
    moduleSelectors: Seq[ModuleSelectorArgument],
    stdoutCharacters: OutputCharacters,
    outputFiles: Seq[OutputFile],
    classGlobs: Seq[ClassGlob],
    frameworkArguments: Seq[ScalaTestArgument.Flagged]
)

private[mill] object TestCommandArguments {

  val separator: String = "--"

  val defaultStdoutCharacters: OutputCharacters = OutputCharacters(Set(OutputLetter.HumanReadable, OutputLetter.Progress))

  private val noArguments: TestCommandArguments =
    TestCommandArguments(Vector.empty, defaultStdoutCharacters, outputFiles = Vector.empty, classGlobs = Nil, frameworkArguments = Nil)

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
        parseFrom(rest, parsed.copy(stdoutCharacters = characters), stdoutGiven = true, workspaceRoot)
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
      case Nil =>
        Left(TestCommandFailure.OutputPathMissing(argument))
      case path :: _ if AllowedFlag.isHeldBy(path) =>
        Left(TestCommandFailure.FrameworkArgumentAmongOwnArguments(path))
      case path :: rest =>
        resolved(argument, path, workspaceRoot).flatMap { resolvedPath =>
          parsed.outputFiles
            .find(_.path == resolvedPath)
            .map(earlier => TestCommandFailure.OutputFilesNamingOneFile(earlier.argument, argument, resolvedPath))
            .toLeft((parsed.copy(outputFiles = parsed.outputFiles :+ OutputFile(argument, characters, resolvedPath)), rest))
        }
    }

  private def resolved(argument: String, path: String, workspaceRoot: Path): Either[TestCommandFailure, Path] =
    try {
      Right(workspaceRoot.resolve(path).normalize())
    } catch {
      case invalid: InvalidPathException => Left(TestCommandFailure.OutputPathInvalid(argument, path, invalid.getReason))
    }
}
