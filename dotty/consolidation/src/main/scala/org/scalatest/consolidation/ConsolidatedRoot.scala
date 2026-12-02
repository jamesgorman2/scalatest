package org.scalatest.consolidation

private[consolidation] final case class ConsolidatedRun(number: RunNumber, assembled: AssembledRun)

private[consolidation] final case class ConsolidatedModule(
  name:        ModuleName,
  times:       TimeRange,
  runs:        Vector[ConsolidatedRun],
  attachments: Attachments
)

private[consolidation] object ConsolidatedModule {

  def of(name: ModuleName, times: TimeRange, runs: Seq[AssembledRun], attachments: Attachments): ConsolidatedModule = {
    val numberedRuns = runs.toVector
      .sortBy(_.worker)(AssembledRun.numberingOrder)
      .zipWithIndex
      .map((run, index) => ConsolidatedRun(RunNumber(index + 1), run))
    ConsolidatedModule(name, times, numberedRuns, attachments)
  }
}

private[consolidation] final case class ConsolidatedRoot(
  buildTool:       BuildTool,
  moduleSelectors: Seq[ModuleSelector],
  times:           TimeRange,
  modules:         Vector[ConsolidatedModule],
  attachments:     Attachments
) {

  def runs: Vector[AssembledRun] = modules.flatMap(_.runs.map(_.assembled))
}
