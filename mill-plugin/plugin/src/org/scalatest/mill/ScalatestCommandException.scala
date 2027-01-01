package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.arguments.{ConsoleOutputArgument, ReporterKind}
import org.scalatest.mill.modules.{ModuleSelectorFailure, ModuleStartFailure, NotTestModuleReason}
import org.scalatest.mill.output.files.OutputFileFailure

import scala.util.control.NoStackTrace

private[mill] enum ScalatestCommandException extends Exception with NoStackTrace {
  case OutputPathMissing(argument: String)
  case OutputPathInvalid(rawPath: String, reason: String)
  case UnexpectedArgument(argument: String)
  case UnexpectedOutputCharacters(reporter: ReporterKind, characters: String)
  case DuplicateConsoleOutput
  case DuplicateOutputFile(path: os.Path)
  case UnexpectedTestArgument(argument: String)
  case InvalidTestArgument(flag: String, values: Seq[String], reason: String)
  case NoModuleSelector
  case NoOutput
  case ModuleSelectorsWithNoTestModule(failures: Seq[ModuleSelectorFailure])
  case NoTestsMatched(testAndSuiteFilterArgs: Seq[String])
  case NotTestModules(reasons: Seq[NotTestModuleReason], startFailures: Seq[ModuleStartFailure])
  case OutputPathIsDirectory(file: os.Path)
  case OutputPathParentIsFile(path: os.Path, file: os.Path)
  case OutputFileNotDeleted(file: os.Path, cause: Throwable)
  case OutputFileNotCreated(file: os.Path, cause: Throwable)
  case ConsolidationFailed(rootFailed: Boolean, modules: Seq[ModuleName], unwrittenFiles: Seq[OutputFileFailure])

  override def getMessage: String = message

  def message: String = {
    def cannotDelete(path: os.Path, reason: String): Seq[String] = Seq(s"cannot delete $path: $reason")

    val msgs: Seq[String] = this match {
      case OutputPathMissing(argument) =>
        Seq(s"$argument must be followed by a path")
      case OutputPathInvalid(rawPath, reason) =>
        Seq(s"$rawPath is not a valid path: $reason")
      case UnexpectedArgument(argument) =>
        Seq(s"unexpected argument $argument")
      case UnexpectedOutputCharacters(reporter, characters) =>
        Seq(s"$reporter does not take ${EnglishList.ofAlternatives(characters.map(_.toString))}")
      case DuplicateConsoleOutput =>
        Seq(s"takes at most one ${ConsoleOutputArgument.flag}")
      case DuplicateOutputFile(path) =>
        Seq(s"duplicate output file $path")
      case UnexpectedTestArgument(argument) =>
        Seq(s"invalid ScalaTest argument $argument")
      case InvalidTestArgument(flag, values, reason) =>
        val givenValues = if (values.isEmpty) "" else s", given ${values.mkString(" ")}"
        Seq(s"ScalaTest argument $flag$givenValues rejected: $reason")
      case NoModuleSelector =>
        Seq("one or more module selectors required")
      case NoOutput =>
        Seq("no output specified")
      case ModuleSelectorsWithNoTestModule(failures) =>
        failures.map(_.line)
      case NoTestsMatched(testAndSuiteFilterArgs) =>
        Seq(s"no tests matched ${testAndSuiteFilterArgs.mkString(" ")} in any selected module")
      case NotTestModules(reasons, startFailures) =>
        val notTestModuleLines = "selected test modules not run:" +: reasons.map(reason => s"  ${reason.line}")
        val startFailureLines = Option.when(startFailures.nonEmpty)(
          "selected test modules cannot start:" +: startFailures.flatMap(_.lines).map("  " + _)
        )
        (notTestModuleLines +: startFailureLines.toSeq).map(_.mkString(System.lineSeparator()))
      case OutputPathIsDirectory(path) =>
        cannotDelete(path, "it is a folder")
      case OutputPathParentIsFile(path, file) =>
        Seq(s"cannot write $path: $file is a file")
      case OutputFileNotDeleted(path, cause) =>
        cannotDelete(path, cause.toString)
      case OutputFileNotCreated(path, cause) =>
        Seq(s"cannot create $path: $cause")
      case ConsolidationFailed(rootFailed, modules, unwrittenFiles) =>
        val failedModules = Option.when(modules.nonEmpty)(s"the tests of ${EnglishList.of(modules.map(_.displayName))}")
        val failedNodes = Seq(Option.when(rootFailed)("the root"), failedModules).flatten
        val failedNodesLine = Option.when(failedNodes.nonEmpty)(s"${EnglishList.of(failedNodes).capitalize} failed")
        failedNodesLine.toSeq ++ unwrittenFiles.map(_.line)
    }

    msgs.map(msg => s"scalatest/test: $msg").mkString(System.lineSeparator())
  }
}
