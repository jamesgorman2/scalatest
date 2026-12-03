package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.FilteringCharacter
import org.scalatest.consolidation.FormattingCharacter
import org.scalatest.consolidation.ModuleName
import scala.util.control.NoStackTrace

private[mill] enum TestCommandFailure extends Exception with NoStackTrace {
  case OutputPathMissing(argument: String)
  case OutputPathInvalid(argument: String, path: String, reason: String)
  case UnexpectedArgument(argument: String)
  case OutputFilesNamingOneFile(earlierArgument: String, laterArgument: String, path: Path)
  case FrameworkArgumentAmongOwnArguments(argument: String)
  case FrameworkArgumentNotPassedOn(argument: String)
  case NoModuleSelector
  case ModuleSelectorsWithNoTestModule(failures: Seq[ModuleSelectorFailure])
  case CannotRunModules(reasons: Seq[CannotRunReason], failedChecks: Seq[FailedModuleCheck])
  case OutputPathIsFolder(file: ConsolidatedOutputFile)
  case OutputFileNotDeleted(file: ConsolidatedOutputFile, cause: Throwable)
  case OutputFilesNotWritten(failures: Seq[OutputFileNotWritten])
  case NodesFailed(rootFailed: Boolean, modules: Seq[ModuleName])

  override def getMessage: String = message

  def message: String = {
    val separator = TestCommandArguments.separator
    val stdoutFlag = OutputArgumentKind.Stdout.flag
    val fileFlag = OutputArgumentKind.File.flag
    val frameworkFlags = EnglishList.of(AllowedFlag.values.toSeq.map(_.text))
    val formattingCharacters = EnglishList.of(FormattingCharacter.values.toSeq.map(_.character.toString))
    val filteringCharacters = EnglishList.of(FilteringCharacter.values.toSeq.map(_.character.toString))
    def described(file: ConsolidatedOutputFile): String = s"${file.path}, the file ${OutputArgumentKind.File.argumentWith(file.letter)} names"
    def cannotDelete(file: ConsolidatedOutputFile, reason: String): String = s"The test command cannot delete ${described(file)}: $reason"
    def cannotWrite(failure: OutputFileNotWritten): String =
      s"The test command cannot write its ${failure.file.letter.outputName} to ${described(failure.file)}: ${failure.cause}" +
        failure.partlyWrittenFileDeleteFailure.fold("")(deleteFailure => s"; it cannot delete the partly written file either: $deleteFailure")
    this match {
      case OutputPathMissing(argument) =>
        s"The test command's $argument takes a path, but none follows it: $argument"
      case OutputPathInvalid(argument, path, reason) =>
        s"The test command's $argument takes a path, but what follows it is not a valid path ($reason): $path"
      case UnexpectedArgument(argument) =>
        s"The test command takes at most one $stdoutFlag and any number of $fileFlag, each $fileFlag followed by a path. " +
          s"An $stdoutFlag holds ${OutputArgumentKind.Stdout.outputLetterSetsText}. " +
          s"An $fileFlag holds ${OutputArgumentKind.File.outputLetterSetsText}. " +
          s"Either may also hold the formatting characters $formattingCharacters and the filtering characters $filteringCharacters. " +
          s"It was given: $argument"
      case OutputFilesNamingOneFile(earlierArgument, laterArgument, path) =>
        s"The test command takes at most one $fileFlag naming each file, but its $earlierArgument and $laterArgument both name $path"
      case FrameworkArgumentAmongOwnArguments(argument) =>
        s"The test command takes ScalaTest's $frameworkFlags only as framework arguments, after a second $separator, but was given among its own arguments: $argument"
      case FrameworkArgumentNotPassedOn(argument) =>
        s"The test command takes only ScalaTest's $frameworkFlags as framework arguments, each with the values ScalaTest's runner takes with it, but was given: $argument"
      case NoModuleSelector =>
        "The test command takes one or more module selectors, but was given none"
      case ModuleSelectorsWithNoTestModule(failures) =>
        failures.map(_.line).mkString("\n")
      case CannotRunModules(reasons, failedChecks) =>
        val cannotRunLines = "The test command cannot run these selected test modules:" +: reasons.map(reason => s"  ${reason.line}")
        val failedCheckLines =
          if (failedChecks.isEmpty) Seq.empty
          else "The tests of these selected test modules cannot start:" +: failedChecks.flatMap(_.lines).map("  " + _)
        (cannotRunLines ++ failedCheckLines).mkString("\n")
      case OutputPathIsFolder(file) =>
        cannotDelete(file, "it is a folder")
      case OutputFileNotDeleted(file, cause) =>
        cannotDelete(file, cause.toString)
      case OutputFilesNotWritten(failures) =>
        failures.map(cannotWrite).mkString("\n")
      case NodesFailed(rootFailed, modules) =>
        val failedModules = Option.when(modules.nonEmpty)(s"the tests of ${EnglishList.of(modules.map(_.value))}")
        val failedNodes = Seq(Option.when(rootFailed)("the root"), failedModules).flatten
        s"${EnglishList.of(failedNodes).capitalize} failed"
    }
  }
}
