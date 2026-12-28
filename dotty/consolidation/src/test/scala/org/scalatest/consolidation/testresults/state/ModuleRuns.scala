package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.ModuleName

private[state] trait ModuleRuns { this: StateBuilders =>

  val addsStructure: String =
    """|structure
       |  suite "CalculatorSuite", class "samples.CalculatorSuite"
       |    test "adds", label "- adds""""

  def runOfModuleGiven(consolidation: ConsolidatedTestResultStateBuilder, name: ModuleName, notations: String*): RunResultStateBuilder = {
    val run = consolidation.module(name).addRun(None)
    runEventsOf(notations*).foreach(run.add)
    run
  }

  def completedRunWhereAddsEndedWith(closingEvent: String): Seq[String] =
    Seq(
      addsStructure,
      s"""|suite "CalculatorSuite": SuiteStarting
          |test "adds": TestStarting
          |test "adds": $closingEvent
          |suite "CalculatorSuite": SuiteCompleted""",
      runCompletes
    )

  def endedRunOfModuleWhereAddsEndedWith(consolidation: ConsolidatedTestResultStateBuilder, name: ModuleName, closingEvent: String): Unit =
    runOfModuleGiven(consolidation, name, completedRunWhereAddsEndedWith(closingEvent)*).end()

  def failedModuleNames(state: ConsolidatedTestResultState): Vector[ModuleName] = state.modules.filter(_.failed).map(_.name)
}
