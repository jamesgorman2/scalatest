package org.scalatest.mill.arguments

private[mill] enum ReporterKind {
  case HumanReadable
  case Progress
  case Json

  override def toString: String = this match {
    case ReporterKind.HumanReadable => "human readable"
    case ReporterKind.Progress => "progress"
    case ReporterKind.Json => "JSON"
  }
}
