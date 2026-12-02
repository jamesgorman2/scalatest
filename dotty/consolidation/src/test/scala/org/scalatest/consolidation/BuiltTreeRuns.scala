package org.scalatest.consolidation

import org.scalatest.Assertions
import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart

private[consolidation] trait BuiltTreeRuns extends ConsolidatedRuns { this: Assertions & GivenWhenThen =>

  final case class RunOfBuiltTree(eventStream: TestRunPart, topLevelSuites: Vector[AssembledNode])

  /** A consolidation whose runs take their top-level suites from the tree each run is added with, not from its events. */
  final class ConsolidationOfBuiltTrees {

    private var treeOfRunBeingAdded = Vector.empty[AssembledNode]

    private val consolidation = new Consolidation(
      moduleSelectors = Vector.empty,
      buildTool = buildTool,
      now = clockAt(0L),
      newRun = (runModule, worker) => {
        val tree = treeOfRunBeingAdded
        RunAssembly(runModule, worker, _ => tree)
      }
    )

    export consolidation.{
      addModuleFailure,
      addProcessEndedBeforeAnyRun,
      addRootFailure,
      hasEndedAbnormally,
      hasTestResult,
      modulesFailingTheTestCommand,
      state
    }

    def endInto(writers: ConsolidatedWriter*): ConsolidationState = BuiltTreeRuns.this.endInto(consolidation)(writers*)

    def addRunOf(run: RunOfBuiltTree, runModule: ModuleName = module): EndedRun =
      addRun(run.topLevelSuites, runModule)(_.addAll(run.eventStream))

    def addRun(topLevelSuites: Vector[AssembledNode], runModule: ModuleName = module)(feedEventStream: RunFeed => Unit): EndedRun = {
      treeOfRunBeingAdded = topLevelSuites
      consolidation.addRun(runModule)(feedEventStream)
    }
  }

  def addsTestEndedAs(outcome: NodeOutcome): BuiltNode.Test = testNode("adds", BuiltExecution.endedAs(outcome))

  def calculatorSuiteHolding(nodes: BuiltNode*): Vector[AssembledNode] = assembledTopLevelSuites(suiteNode("CalculatorSuite")(nodes*))

  def calculatorSuiteEndedAs(outcome: NodeOutcome)(nodes: BuiltNode*): Vector[AssembledNode] =
    assembledTopLevelSuites(suiteNode("CalculatorSuite", BuiltExecution.endedAs(outcome))(nodes*))

  val calculatorSuiteWithAddsSucceeded: Vector[AssembledNode] = calculatorSuiteHolding(testNode("adds", BuiltExecution.succeeded))

  val runWithAddsSucceeded: RunOfBuiltTree = RunOfBuiltTree(runWithSucceededTest, calculatorSuiteWithAddsSucceeded)

  def startedOnBuiltTrees(): ConsolidationOfBuiltTrees = new ConsolidationOfBuiltTrees

  def startedWithOtherModuleCompleted(): ConsolidationOfBuiltTrees = {
    val consolidation = startedOnBuiltTrees()
    consolidation.addRunOf(runWithAddsSucceeded, otherModule)
    consolidation
  }

  def givenAnotherModuleCompleted(): ConsolidationOfBuiltTrees = {
    Given("a consolidation with a run of another module that ends completed and whose test succeeds")
    startedWithOtherModuleCompleted()
  }
}
