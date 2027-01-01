package org.scalatest.mill.arguments

import org.scalatest.arguments.RawArguments
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.ScalatestCommandException.UnexpectedArgument
import org.scalatest.mill.arguments.ConsolidationReporterArgument.{HumanReadable, Json, Progress, ProgressAndHumanReadable}
import org.scalatest.mill.arguments.FileOutputArgument.aboveFilesystemRoot

import java.nio.file.InvalidPathException

/** The `-f` output arguments, each with the path of its file as given. */
private[mill] final case class FileOutputArgument(reporters: Seq[(ConsolidationReporterArgument, os.FilePath)]) {
  def append(reporter: ConsolidationReporterArgument, path: os.FilePath): FileOutputArgument =
    FileOutputArgument(reporters :+ (reporter, path))

  /**
   * Resolve each path, failing where one resolves above the filesystem root or two resolve to the same file.
   */
  def resolvedAgainst(workspaceRoot: os.Path): Either[ScalatestCommandException, Seq[(ConsolidationReporterArgument, os.Path)]] =
    reporters.foldLeft[Either[ScalatestCommandException, Seq[(ConsolidationReporterArgument, os.Path)]]](Right(Seq.empty)) {
      case (resolvedSoFar, (reporter, path)) =>
        for {
          resolved     <- resolvedSoFar
          resolvedPath <- resolvedFrom(workspaceRoot, path)
          _ <- resolved
            .collectFirst { case (_, `resolvedPath`) =>
              ScalatestCommandException.DuplicateOutputFile(resolvedPath)
            }
            .toLeft(())
        } yield resolved :+ (reporter, resolvedPath)
    }

  private def resolvedFrom(
    workspaceRoot: os.Path,
    path:          os.FilePath
  ): Either[ScalatestCommandException, os.Path] =
    try {
      Right(path.resolveFrom(workspaceRoot))
    } catch {
      case os.PathError.AbsolutePathOutsideRoot =>
        Left(ScalatestCommandException.OutputPathInvalid(path.toString, aboveFilesystemRoot))
    }
}

private[mill] object FileOutputArgument {

  val flag: String = "-f"

  private val aboveFilesystemRoot: String = "resolves above the filesystem root"

  def filePathFrom(rawPath: String): Either[ScalatestCommandException, os.FilePath] =
    try {
      Right(os.FilePath(rawPath))
    } catch {
      case invalid: InvalidPathException => Left(ScalatestCommandException.OutputPathInvalid(rawPath, invalid.getReason))
      case os.PathError.AbsolutePathOutsideRoot => Left(ScalatestCommandException.OutputPathInvalid(rawPath, aboveFilesystemRoot))
    }

  final class Parser extends PrefixMatchingParser {

    override val flag: String = FileOutputArgument.flag

    override protected def parse(
      value:              String,
      followingArguments: RawArguments,
      parsedArguments:    ConsolidationArguments
    ): ConsolidationArgumentParseResult =
      Some(
        followingArguments match {
          case rawPath +: tail if !rawPath.startsWith("-") =>
            for {
              reporter <- value match {
                case ProgressAndHumanReadable.Flag(characters) => ReporterParser.File.progressAndHumanReadable(characters)
                case Progress.Flag(characters) => ReporterParser.File.progress(characters)
                case HumanReadable.Flag(characters) => ReporterParser.File.humanReadable(characters)
                case Json.Flag(characters) => ReporterParser.File.json(characters)
                case _ => Left(UnexpectedArgument(s"$flag$value"))
              }
              path <- filePathFrom(rawPath)
            } yield {
              parsedArguments.withFileOutput(reporter, path) -> tail
            }
          case _ => Left(ScalatestCommandException.OutputPathMissing(flag))
        }
      )
  }
}
