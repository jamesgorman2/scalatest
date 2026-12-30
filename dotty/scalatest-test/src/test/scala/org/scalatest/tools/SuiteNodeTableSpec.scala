package org.scalatest.tools

import java.io.ByteArrayOutputStream
import org.scalatest.ScopePlace
import org.scalatest.Suite
import org.scalatest.events.NodeId
import org.scalatest.events.StructureNode
import org.scalatest.events.SuiteId
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SuiteNodeTableSpec extends AnyWordSpec with Matchers {

  private val outerId = SuiteId("samples.Outer")
  private val innerId = SuiteId("samples.Inner")
  private val outerTestClass = TestClassName("samples.Ledger")
  private val outerNode = NodeId.topLevelSuite(outerId, 0)
  private val scopeNode = NodeId.scope(outerNode, "s", 0)
  private val testInScope = NodeId.test(outerNode, TestName("s t"))
  private val innerNode = NodeId.nestedSuite(outerNode, innerId, 0)
  private val testOfInner = NodeId.test(innerNode, TestName("i"))

  private val earlierVerdict = FilterVerdict(isDropped = false, isIgnored = true)
  private val laterVerdict = FilterVerdict(isDropped = true, isIgnored = false)

  private val outerWithScopeAndNestedSuite: SuiteStructure =
    SuiteStructure(
      new Suite {},
      "Outer",
      outerId,
      TestClassName("samples.Outer"),
      List(ScopeOrTest.Scope("s", "s", "s", List(ScopeOrTest.Test("t", TestName("s t"), "- t")))),
      List(SuiteStructure(new Suite {}, "Inner", innerId, TestClassName("samples.Inner"), List(ScopeOrTest.Test("i", TestName("i"), "- i")), Nil, false)),
      testsBeforeNestedSuites = false,
      Map(TestName("s t") -> earlierVerdict)
    )

  private final class TablesOfOuterSuite {
    val emitter: TestEventLogEmitter = TestEventLogEmitter.appendingTo(new ByteArrayOutputStream)
    val outer: SuiteNodeTable = emitter.synchronized(SuiteNodeTable.ofTopLevelSuite(emitter, outerWithScopeAndNestedSuite, 0, outerTestClass)._1)

    def inner: SuiteNodeTable = outer.nestedSuites(0)

    def underLock[A](body: => A): A = emitter.synchronized(body)

    def newExecution(): Execution = new Execution(emitter)

    def numberExecutions(count: Int, executions: NodeExecutions): Unit =
      (1 to count).foreach(_ => executions.indexOf(newExecution()))

    def newExecutionNumberedBeforeTheCurrent(number: Int, executions: NodeExecutions): Execution = {
      numberExecutions(number - 1, executions)
      val numbered = newExecution()
      executions.indexOf(numbered)
      numberExecutions(1, executions)
      numbered
    }
  }

  "An execution" should {
    "number the suites started in it from 0 by suite ID" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val execution = tables.newExecution()
        List(innerId, innerId, outerId, innerId).map(execution.indexOfStartingSuite) shouldBe List(0, 1, 0, 2)
      }
    }
  }

  "The executions of a node" should {
    "be the same for each request of that node" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        tables.outer.executionsOf(scopeNode) should be theSameInstanceAs tables.outer.executionsOf(scopeNode)
      }
    }

    "number each execution from 1 in the order first asked for, keeping each one's number" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val executions = tables.outer.executionsOf(scopeNode)
        val first = tables.newExecution()
        val second = tables.newExecution()
        List(first, second, first).map(executions.indexOf) shouldBe List(1, 2, 1)
      }
    }

    "take the latest open execution as the current one, and an earlier open one once the latest closes" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val executions = tables.outer.executionsOf(scopeNode)
        val second = tables.newExecution()
        executions.indexOf(tables.newExecution())
        executions.indexOf(second)
        val currentWhileOpen = executions.indexOfCurrent
        executions.close(second)
        List(currentWhileOpen, executions.indexOfCurrent) shouldBe List(2, 1)
      }
    }

    "take the last execution numbered as the current one where none is open" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val executions = tables.outer.executionsOf(scopeNode)
        val numberedFirst = tables.newExecution()
        val numberedLast = tables.newExecution()
        executions.indexOf(numberedFirst)
        executions.indexOf(numberedLast)
        executions.close(numberedLast)
        executions.close(numberedFirst)
        executions.indexOfCurrent shouldBe 2
      }
    }

    "number a new execution as the current one where none has been numbered" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val executions = tables.outer.executionsOf(scopeNode)
        List(executions.indexOfCurrent, executions.indexOfCurrent) shouldBe List(1, 1)
      }
    }
  }

  "The execution path above a test" should {
    "hold the number of the named execution of its suite and of each scope it is in" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val ofSuite = tables.newExecutionNumberedBeforeTheCurrent(2, tables.outer.executionsOf(outerNode))
        val ofScope = tables.newExecutionNumberedBeforeTheCurrent(3, tables.outer.executionsOf(scopeNode))
        val named = NamedExecutions(ofNodeAbove = None, ofSuite = ofSuite, ofScopes = Map(List(ScopePlace("s", 0)) -> ofScope), ofOwnNode = None)
        tables.outer.executionPathAbove(testInScope, Some(named)) shouldBe Vector(2, 3)
      }
    }

    "hold the number of the current execution of its suite and of each scope it is in where no execution is named" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        tables.numberExecutions(2, tables.outer.executionsOf(outerNode))
        tables.numberExecutions(3, tables.outer.executionsOf(scopeNode))
        tables.outer.executionPathAbove(testInScope, None) shouldBe Vector(2, 3)
      }
    }

    "begin with the number of the execution of each suite its suite is nested in" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val ofOuter = tables.newExecutionNumberedBeforeTheCurrent(2, tables.outer.executionsOf(outerNode))
        val ofInner = tables.newExecutionNumberedBeforeTheCurrent(3, tables.inner.executionsOf(innerNode))
        val namedOfOuter = NamedExecutions(ofNodeAbove = None, ofSuite = ofOuter, ofScopes = Map.empty, ofOwnNode = None)
        val named = NamedExecutions(ofNodeAbove = Some(namedOfOuter), ofSuite = ofInner, ofScopes = Map.empty, ofOwnNode = None)
        tables.inner.executionPathAbove(testOfInner, Some(named)) shouldBe Vector(2, 3)
      }
    }
  }

  "The execution path above a suite nested in a test" should {
    "hold the numbers of the executions of the outer suite, of the test's scopes and of the test" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val ofOuter = tables.newExecutionNumberedBeforeTheCurrent(2, tables.outer.executionsOf(outerNode))
        val ofScope = tables.newExecutionNumberedBeforeTheCurrent(3, tables.outer.executionsOf(scopeNode))
        val ofTest = tables.newExecutionNumberedBeforeTheCurrent(4, tables.outer.executionsOf(testInScope))
        val namedOfOuter = NamedExecutions(ofNodeAbove = None, ofSuite = ofOuter, ofScopes = Map(List(ScopePlace("s", 0)) -> ofScope), ofOwnNode = Some(ofTest))
        val named = NamedExecutions(ofNodeAbove = Some(namedOfOuter), ofSuite = tables.newExecution(), ofScopes = Map.empty, ofOwnNode = None)
        val nestedInTest = tables.outer.addSuite(NodeId.nestedSuite(testInScope, innerId, 0), testInScope, "Inner", innerId, TestClassName("samples.Inner"))
        nestedInTest.executionPathAboveSuite(Some(named)) shouldBe Vector(2, 3, 4)
      }
    }
  }

  "The execution a node table gives a starting run" should {
    "be the one kept for the next run, once" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val kept = tables.newExecution()
        tables.outer.keepForNextRun(kept)
        List(tables.outer.takeExecutionForStartingRun(), tables.outer.takeExecutionForStartingRun()).map(_ eq kept) shouldBe List(true, false)
      }
    }

    "be a new one where the kept one was forgotten as unrun" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val kept = tables.newExecution()
        tables.outer.keepForNextRun(kept)
        tables.outer.forgetUnrunExecution(kept)
        tables.outer.takeExecutionForStartingRun() should not be theSameInstanceAs(kept)
      }
    }

    "be the kept one where another execution was forgotten as unrun" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val kept = tables.newExecution()
        tables.outer.keepForNextRun(kept)
        tables.outer.forgetUnrunExecution(tables.newExecution())
        tables.outer.takeExecutionForStartingRun() should be theSameInstanceAs kept
      }
    }
  }

  "A further structure of a top-level suite" should {
    "repeat the suite's test class" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val further = tables.outer.replaceLatestStructure(List(ScopeOrTest.Test("added", TestName("added"), "- added")))
        further.collect { case suite: StructureNode.Suite => suite.testClass } shouldBe Vector(Some(outerTestClass))
      }
    }
  }

  "Filtering the tests of a later structure" should {
    "keep the verdict the first structure gave a test over a new one" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        tables.outer.filterKeepingEarlier(List(TestName("s t")), _ => laterVerdict).get(TestName("s t")) shouldBe Some(earlierVerdict)
      }
    }

    "give a test absent from the first structure the new verdict, and keep that verdict over a later one" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        val first = tables.outer.filterKeepingEarlier(List(TestName("added")), _ => earlierVerdict)
        val later = tables.outer.filterKeepingEarlier(List(TestName("added")), _ => laterVerdict)
        List(first, later).map(_.get(TestName("added"))) shouldBe List(Some(earlierVerdict), Some(earlierVerdict))
      }
    }

    "return the verdicts of only the tests it is given" in {
      val tables = new TablesOfOuterSuite
      tables.underLock {
        tables.outer.filterKeepingEarlier(List(TestName("added")), _ => laterVerdict).keySet shouldBe Set(TestName("added"))
      }
    }
  }
}
