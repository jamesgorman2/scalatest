package org.scalatest.tools

import java.io.ByteArrayOutputStream
import org.scalatest.Suite
import org.scalatest.events.NodeId
import org.scalatest.events.SuiteId
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class RegisteredSuiteSpec extends AnyWordSpec with Matchers {

  private val outerId = SuiteId("samples.Outer")
  private val innerId = SuiteId("samples.Inner")
  private val unknownId = SuiteId("samples.Unknown")
  private val outerNode = NodeId.topLevelSuite(outerId, 0)
  private val testName = TestName("t")
  private val testNode = NodeId.test(outerNode, testName)
  private val unknownNode = NodeId.nestedSuite(outerNode, unknownId, 0)
  private val nestedTestName = TestName("i")
  private val scopesAndTestsOfOneTest = List(ScopeOrTest.Test("i", nestedTestName, "- i"))

  private def structureOf(suiteId: SuiteId, scopesAndTests: List[ScopeOrTest], nestedSuites: List[SuiteStructure]): SuiteStructure =
    SuiteStructure(new Suite {}, suiteId.value, suiteId, TestClassName(suiteId.value), scopesAndTests, nestedSuites, testsBeforeNestedSuites = false)

  private val outerNestingTwoInner: SuiteStructure =
    structureOf(
      outerId,
      List(ScopeOrTest.Test("t", testName, "- t")),
      List(structureOf(innerId, Nil, Nil), structureOf(innerId, Nil, Nil))
    )

  private final class Registrations {
    val emitter: TestEventLogEmitter = TestEventLogEmitter.appendingTo(new ByteArrayOutputStream)
    val outer: RegisteredSuite = new RegisteredSuite(emitter, new Suite {}, None)
    val outerTable: SuiteNodeTable = emitter.synchronized {
      val (table, _) = SuiteNodeTable.ofTopLevelSuite(emitter, outerNestingTwoInner, 0, outerNestingTwoInner.className)
      outer.fixNodeFrom(table)
      table
    }

    def underLock[A](body: => A): A = emitter.synchronized(body)

    def newNestedInRunOf(registration: RegisteredSuite): RegisteredSuite =
      new RegisteredSuite(emitter, new Suite {}, Some(new InRunOfSuite(registration, None)))

    def newNestedInRunOfOuter(): RegisteredSuite = newNestedInRunOf(outer)

    def newNestedInTestOfOuter(): RegisteredSuite = {
      val executionOfTest = new Execution(emitter)
      val executionsOfTest = NamedExecutions(ofNodeAbove = None, ofSuite = new Execution(emitter), ofScopes = Map.empty, ofOwnNode = Some(executionOfTest))
      new RegisteredSuite(emitter, new Suite {}, Some(new InExecutionOfTest(outer, testName, executionOfTest, () => executionsOfTest)))
    }

    def newStartedInNoOtherSuite(): RegisteredSuite = new RegisteredSuite(emitter, new Suite {}, None)
  }

  "A registration of an emitter's run" should {
    "fail where its node table is read without the emitter's lock" in {
      val registrations = new Registrations
      val registration = registrations.newStartedInNoOtherSuite()
      (the[AssertionError] thrownBy registration.table).getMessage should include ("The test event log emitter's lock is not held")
      registrations.underLock(registration.table) shouldBe None
    }
  }

  "A registration fixing its node" when {
    "it was started in no other suite" should {
      "take no node table" in {
        val registrations = new Registrations
        val registration = registrations.newStartedInNoOtherSuite()
        registrations.underLock {
          registration.fixNode(Some(innerId)) shouldBe None
          (registration.isNodeFixed, registration.isTableSettled, registration.table) shouldBe ((true, true, None))
        }
      }
    }

    "it was started in the run of a suite of the same suite ID" should {
      "take that suite's node table" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(outerId))
          registration.table.map(_ eq registrations.outerTable) shouldBe Some(true)
        }
      }

      "take the execution of that suite's run" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(outerId))
          registration.executionOfRun() should be theSameInstanceAs registrations.outer.executionOfRun()
        }
      }
    }

    "it was started in the run of another suite" should {
      "take the node table of the nested suite of its suite ID" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(innerId))
          registration.table.map(_ eq registrations.outerTable.nestedSuites(0)) shouldBe Some(true)
        }
      }

      "take the node table of the next nested suite of its suite ID where an earlier one started in the same run" in {
        val registrations = new Registrations
        val first = registrations.newNestedInRunOfOuter()
        val second = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          first.fixNode(Some(innerId))
          second.fixNode(Some(innerId))
          second.table.map(_ eq registrations.outerTable.nestedSuites(1)) shouldBe Some(true)
        }
      }

      "leave its table unsettled, awaiting its name, where the outer suite's structure holds no suite at its place" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(unknownId)) shouldBe None
          (registration.isNodeFixed, registration.isTableSettled, registration.table) shouldBe ((true, false, None))
        }
      }

      "take no node table where the outer suite has none" in {
        val registrations = new Registrations
        val outerWithNoTable = registrations.newStartedInNoOtherSuite()
        val registration = registrations.newNestedInRunOf(outerWithNoTable)
        registrations.underLock {
          outerWithNoTable.fixNode(None)
          registration.fixNode(Some(innerId)) shouldBe None
          (registration.isTableSettled, registration.table) shouldBe ((true, None))
        }
      }
    }

    "it was started in a test of another suite" should {
      "leave its table unsettled, awaiting its name, where the outer suite's structure holds no suite under that test" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInTestOfOuter()
        registrations.underLock {
          registration.fixNode(Some(innerId)) shouldBe None
          (registration.isNodeFixed, registration.isTableSettled) shouldBe ((true, false))
        }
      }
    }

    "a structure awaits its settled table" should {
      "return that table with the structure built for it" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.structureOnceTableIsSettled(_ => scopesAndTestsOfOneTest)
          registration.fixNode(Some(innerId)) shouldBe Some((registrations.outerTable.nestedSuites(0), scopesAndTestsOfOneTest))
        }
      }
    }

    "its run was asked to start before its node was fixed" should {
      "start that run with the execution its node table keeps for the next run" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          val table = registrations.outerTable.nestedSuites(0)
          val kept = new Execution(registrations.emitter)
          table.keepForNextRun(kept)
          registration.startRunOnceNodeIsFixed()
          registration.fixNode(Some(innerId))
          table.keepForNextRun(new Execution(registrations.emitter))
          registration.executionOfRun() should be theSameInstanceAs kept
        }
      }
    }

    "its node is already fixed" should {
      "keep its node table" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(innerId))
          registration.fixNode(Some(outerId)) shouldBe None
          registration.table.map(_ eq registrations.outerTable.nestedSuites(0)) shouldBe Some(true)
        }
      }
    }
  }

  "A registration awaiting its name for a new node" when {
    "started in the run of another suite" should {
      "add a node table of that name under the outer suite's node, and return its structure" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(unknownId))
          val structure = registration.addNewNode(Some("Unknown"))
          registration.table.map(table => (table.node, table.name, table.parent)) shouldBe Some((unknownNode, "Unknown", Some(outerNode)))
          structure.map(_.map(_.id)) shouldBe Some(Vector(unknownNode))
        }
      }
    }

    "started in a test of another suite" should {
      "add a node table under the test's node" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInTestOfOuter()
        registrations.underLock {
          registration.fixNode(Some(innerId))
          registration.addNewNode(Some("Inner"))
          registration.table.map(table => (table.node, table.parent)) shouldBe Some((NodeId.nestedSuite(testNode, innerId, 0), Some(testNode)))
        }
      }
    }

    "a structure awaits its settled table" should {
      "return the structure built for its new table" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(unknownId))
          registration.structureOnceTableIsSettled(_ => scopesAndTestsOfOneTest)
          registration.addNewNode(Some("Unknown")).map(_.map(_.id)) shouldBe Some(Vector(unknownNode, NodeId.test(unknownNode, nestedTestName)))
        }
      }
    }

    "given no name" should {
      "settle with no node table" in {
        val registrations = new Registrations
        val registration = registrations.newNestedInRunOfOuter()
        registrations.underLock {
          registration.fixNode(Some(unknownId))
          registration.addNewNode(None) shouldBe None
          (registration.isTableSettled, registration.table) shouldBe ((true, None))
        }
      }
    }
  }

  "A registration's claim to read its instance's suite ID" should {
    "succeed once, where its node is not fixed and it can have a node table" in {
      val registrations = new Registrations
      val registration = registrations.newNestedInRunOfOuter()
      registrations.underLock {
        List(registration.tryClaimSuiteIdRead(), registration.tryClaimSuiteIdRead()) shouldBe List(true, false)
      }
    }

    "fail where its run has read a suite ID" in {
      val registrations = new Registrations
      val registration = registrations.newNestedInRunOfOuter()
      registrations.underLock {
        registration.keepSuiteIdItsRunRead(innerId)
        registration.tryClaimSuiteIdRead() shouldBe false
      }
    }

    "fail where it can have no node table" in {
      val registrations = new Registrations
      val registration = registrations.newStartedInNoOtherSuite()
      registrations.underLock {
        registration.tryClaimSuiteIdRead() shouldBe false
      }
    }

    "fail where its node is fixed" in {
      val registrations = new Registrations
      val registration = registrations.newNestedInRunOfOuter()
      registrations.underLock {
        registration.fixNode(Some(innerId))
        registration.tryClaimSuiteIdRead() shouldBe false
      }
    }
  }

  "A registration's claim to read its instance's suite name" should {
    "succeed once, where a new node awaits its name" in {
      val registrations = new Registrations
      val registration = registrations.newNestedInRunOfOuter()
      registrations.underLock {
        registration.fixNode(Some(unknownId))
        List(registration.tryClaimSuiteNameRead(), registration.tryClaimSuiteNameRead()) shouldBe List(true, false)
      }
    }

    "fail where its run has read a suite name" in {
      val registrations = new Registrations
      val registration = registrations.newNestedInRunOfOuter()
      registrations.underLock {
        registration.fixNode(Some(unknownId))
        registration.keepSuiteNameItsRunRead("Unknown")
        registration.tryClaimSuiteNameRead() shouldBe false
      }
    }

    "fail where no new node awaits its name" in {
      val registrations = new Registrations
      val registration = registrations.newNestedInRunOfOuter()
      registrations.underLock {
        registration.fixNode(Some(innerId))
        registration.tryClaimSuiteNameRead() shouldBe false
      }
    }
  }
}
