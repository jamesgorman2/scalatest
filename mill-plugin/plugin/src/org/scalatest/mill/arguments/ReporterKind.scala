package org.scalatest.mill.arguments

private[mill] enum ReporterKind {
  case HumanReadable
  case Progress
  case ProgressOnConsole
  case ProgressAndHumanReadable
  case ProgressAndHumanReadableOnConsole
  case Json

  override def toString: String = this match {
    case ReporterKind.HumanReadable => "human readable output"
    case ReporterKind.Progress => "progress output"
    case ReporterKind.ProgressOnConsole => "progress output on the console"
    case ReporterKind.ProgressAndHumanReadable => "progress and human readable output"
    case ReporterKind.ProgressAndHumanReadableOnConsole => "progress and human readable output on the console"
    case ReporterKind.Json => "JSON output"
  }
}
