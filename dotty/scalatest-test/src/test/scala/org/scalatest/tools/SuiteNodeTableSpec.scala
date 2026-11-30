package org.scalatest.tools

import java.io.ByteArrayOutputStream
import org.scalatest.ScopePlace
import org.scalatest.Suite
import org.scalatest.events.NodeId
import org.scalatest.events.SuiteId
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SuiteNodeTableSpec extends AnyWordSpec with Matchers {

  private val outerId = SuiteId("samples.Outer")
  private val innerId = SuiteId("samples.Inner")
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

  private final class Table {
    val emitter: TestEventLogEmitter = TestEventLogEmitter.appendingTo(new ByteArrayOutputStream)
    val outer: SuiteNodeTable = emitter.synchronized(SuiteNodeTable.ofTopLevelSuite(emitter, outerWithScopeAndNestedSuite, 0)._1)

    def inner: SuiteNodeTable = outer.nestedSuites(0)

    def underLock[A](body: => A): A = emitter.synchronized(body)

    def execution(): Execution = new Execution(emitter)

    def executionNumbered(number: Int, executions: NodeExecutions): Execution = {
      (1 until number).foreach(_ => executions.indexOf(execution()))
      val numbered = execution()
      executions.indexOf(numbered)
      numbered
    }
  }

  "An execution" should {
    "number the suites started in it from 0 by suite ID" in {
      val table = new Table
      table.underLock {
        val execution = table.execution()
        List(innerId, innerId, outerId, innerId).map(execution.indexOfStartingSuite) shouldBe List(0, 1, 0, 2)
      }
    }
  }

  "The executions of a node" should {
    "be the same for each request of that node" in {
      val table = new Table
      table.underLock {
        table.outer.executionsOf(scopeNode) should be theSameInstanceAs table.outer.executionsOf(scopeNode)
      }
    }

    "number each execution from 1 in the order first asked for, keeping each one's number" in {
      val table = new Table
      table.underLock {
        val executions = table.outer.executionsOf(scopeNode)
        val first = table.execution()
        val second = table.execution()
        List(first, second, first).map(executions.indexOf) shouldBe List(1, 2, 1)
      }
    }

    "take the latest open execution as the current one, and an earlier open one once the latest closes" in {
      val table = new Table
      table.underLock {
        val executions = table.outer.executionsOf(scopeNode)
        val second = table.execution()
        executions.indexOf(table.execution())
        executions.indexOf(second)
        val currentWhileOpen = executions.indexOfCurrent
        executions.close(second)
        List(currentWhileOpen, executions.indexOfCurrent) shouldBe List(2, 1)
      }
    }

    "take the last execution numbered as the current one where none is open" in {
      val table = new Table
      table.underLock {
        val executions = table.outer.executionsOf(scopeNode)
        val first = table.execution()
        val second = table.execution()
        executions.indexOf(second)
        executions.indexOf(first)
        executions.close(first)
        executions.close(second)
        executions.indexOfCurrent shouldBe 2
      }
    }

    "number a new execution as the current one where none has been numbered" in {
      val table = new Table
      table.underLock {
        val executions = table.outer.executionsOf(scopeNode)
        List(executions.indexOfCurrent, executions.indexOfCurrent) shouldBe List(1, 1)
      }
    }
  }

  "The execution path above a test" should {
    "hold the number of the named execution of its suite and of each scope it is in" in {
      val table = new Table
      table.underLock {
        val ofSuite = table.executionNumbered(2, table.outer.executionsOf(outerNode))
        val ofScope = table.executionNumbered(3, table.outer.executionsOf(scopeNode))
        val named = NamedExecutions(None, ofSuite, Map(List(ScopePlace("s", 0)) -> ofScope), None)
        table.outer.executionPathAbove(testInScope, Some(named)) shouldBe Vector(2, 3)
      }
    }

    "hold the number of the current execution of its suite and of each scope it is in where no execution is named" in {
      val table = new Table
      table.underLock {
        table.executionNumbered(2, table.outer.executionsOf(outerNode))
        table.executionNumbered(3, table.outer.executionsOf(scopeNode))
        table.outer.executionPathAbove(testInScope, None) shouldBe Vector(2, 3)
      }
    }

    "begin with the number of the execution of each suite its suite is nested in" in {
      val table = new Table
      table.underLock {
        val ofOuter = table.executionNumbered(2, table.outer.executionsOf(outerNode))
        val ofInner = table.executionNumbered(3, table.inner.executionsOf(innerNode))
        val named = NamedExecutions(Some(NamedExecutions(None, ofOuter, Map.empty, None)), ofInner, Map.empty, None)
        table.inner.executionPathAbove(testOfInner, Some(named)) shouldBe Vector(2, 3)
      }
    }
  }

  "The execution path above a suite nested in a test" should {
    "hold the numbers of the executions of the outer suite, of the test's scopes and of the test" in {
      val table = new Table
      table.underLock {
        val ofOuter = table.executionNumbered(2, table.outer.executionsOf(outerNode))
        val ofScope = table.executionNumbered(3, table.outer.executionsOf(scopeNode))
        val ofTest = table.executionNumbered(4, table.outer.executionsOf(testInScope))
        val named = NamedExecutions(Some(NamedExecutions(None, ofOuter, Map(List(ScopePlace("s", 0)) -> ofScope), Some(ofTest))), table.execution(), Map.empty, None)
        val nestedInTest = table.outer.addSuite(NodeId.nestedSuite(testInScope, innerId, 0), testInScope, "Inner", innerId, TestClassName("samples.Inner"))
        nestedInTest.executionPathAboveSuite(Some(named)) shouldBe Vector(2, 3, 4)
      }
    }
  }

  "The execution a node table gives a starting run" should {
    "be the one kept for the next run, once" in {
      val table = new Table
      table.underLock {
        val kept = table.execution()
        table.outer.keepForNextRun(kept)
        List(table.outer.takeExecutionForStartingRun(), table.outer.takeExecutionForStartingRun()).map(_ eq kept) shouldBe List(true, false)
      }
    }

    "be a new one where the kept one was forgotten as unrun" in {
      val table = new Table
      table.underLock {
        val kept = table.execution()
        table.outer.keepForNextRun(kept)
        table.outer.forgetUnrunExecution(kept)
        table.outer.takeExecutionForStartingRun() should not be theSameInstanceAs(kept)
      }
    }

    "be the kept one where another execution was forgotten as unrun" in {
      val table = new Table
      table.underLock {
        val kept = table.execution()
        table.outer.keepForNextRun(kept)
        table.outer.forgetUnrunExecution(table.execution())
        table.outer.takeExecutionForStartingRun() should be theSameInstanceAs kept
      }
    }
  }

  "Filtering the tests of a further structure" should {
    "keep the verdict the first structure gave a test over a new one" in {
      val table = new Table
      table.underLock {
        table.outer.filterKeepingEarlier(List(TestName("s t")), _ => laterVerdict) shouldBe Map(TestName("s t") -> earlierVerdict)
      }
    }

    "give a test the first structure did not hold the new verdict, and keep it over a later one" in {
      val table = new Table
      table.underLock {
        val first = table.outer.filterKeepingEarlier(List(TestName("added")), _ => earlierVerdict)
        val later = table.outer.filterKeepingEarlier(List(TestName("added")), _ => laterVerdict)
        List(first, later) shouldBe List(Map(TestName("added") -> earlierVerdict), Map(TestName("added") -> earlierVerdict))
      }
    }

    "return the verdicts of only the tests it is given" in {
      val table = new Table
      table.underLock {
        table.outer.filterKeepingEarlier(List(TestName("added")), _ => laterVerdict).keySet shouldBe Set(TestName("added"))
      }
    }
  }
}
