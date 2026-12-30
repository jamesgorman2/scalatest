package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.WorkerResultEntry
import org.scalatest.events.{ NodeId, SuiteId, TestClassName, TestName }
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class WorkerResultTestsSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val ledger = TestClassName("samples.LedgerSuite")

  private val ledgerSuite = NodeId.topLevelSuite(SuiteId("samples.LedgerSuite"), index = 0)

  private def auditSuiteIn(parent: NodeId, index: Int = 0): NodeId = NodeId.nestedSuite(parent, SuiteId("samples.AuditSuite"), index)

  private def testIn(suite: NodeId, name: String): NodeId = NodeId.test(suite, TestName(name))

  private val ledgerSuiteNestingAuditSuite: String =
    """|structure
       |  suite "LedgerSuite", class "samples.LedgerSuite"
       |    suite "AuditSuite", class "samples.AuditSuite"
       |      test "audits", label "- audits""""

  private val ledgerSuiteWithIgnoredTest: String =
    """|structure
       |  suite "LedgerSuite", class "samples.LedgerSuite"
       |    test "closes", label "- closes", ignored"""

  private def resultGiven(notations: String*)(entries: WorkerResultEntry*): WorkerResultTests = {
    val events = runEventsOf(notations*).foldLeft(RunEventState.empty)((before, event) => before.add(event.decoded))
    WorkerResultTests.of(events.structure, events.executions, entries.toVector)
  }

  private def testsNamedGiven(notations: String*)(entries: WorkerResultEntry*): Set[NodeId] = resultGiven(notations*)(entries*).tests

  "The entries of a worker's result" when {

    "two test classes each have a test of the same name" should {
      "name only the test of the entry's test class" in {
        testsNamedGiven(
          """|structure
             |  suite "LedgerSuite", class "samples.LedgerSuite"
             |    test "closes", label "- closes"""",
          """|structure
             |  suite "InvoiceSuite", class "samples.InvoiceSuite"
             |    test "closes", label "- closes""""
        )(WorkerResultEntry(ledger, "closes")) shouldBe Set(testIn(ledgerSuite, "closes"))
      }
    }

    "the entry's test class ran in a wrapper suite" should {
      "name the wrapper suite's test" in {
        testsNamedGiven(
          """|structure
             |  suite "RetryingSuite", class "samples.RetryingSuite", test class "samples.LedgerSuite"
             |    test "closes", label "- closes""""
        )(WorkerResultEntry(ledger, "closes")) shouldBe Set(testIn(NodeId.topLevelSuite(SuiteId("samples.RetryingSuite"), index = 0), "closes"))
      }
    }

    "a test is in a nested suite whose suite ID differs from the top-level suite's" should {
      "name it by the nested suite's suite ID, a full stop and its test name" in {
        testsNamedGiven(ledgerSuiteNestingAuditSuite)(WorkerResultEntry(ledger, "samples.AuditSuite.audits")) shouldBe
          Set(testIn(auditSuiteIn(ledgerSuite), "audits"))
      }
      "not name it by its test name alone" in {
        testsNamedGiven(ledgerSuiteNestingAuditSuite)(WorkerResultEntry(ledger, "audits")) shouldBe empty
      }
    }

    "a test is in a nested suite that has the suite ID of the top-level suite" should {
      "name it by its test name alone" in {
        testsNamedGiven(
          """|structure
             |  suite "LedgerSuite", class "samples.LedgerSuite"
             |    suite "AuditSuite", class "samples.AuditSuite", id "samples.LedgerSuite"
             |      test "audits", label "- audits""""
        )(WorkerResultEntry(ledger, "audits")) shouldBe
          Set(testIn(NodeId.nestedSuite(ledgerSuite, SuiteId("samples.LedgerSuite"), index = 0), "audits"))
      }
    }

    "two tests of the entry's test class have the text of the entry" should {
      "name both if they are in nested suites with the same suite ID" in {
        testsNamedGiven(
          """|structure
             |  suite "LedgerSuite", class "samples.LedgerSuite"
             |    suite "AuditSuite", class "samples.AuditSuite"
             |      test "audits", label "- audits"
             |    suite "AuditSuite", class "samples.AuditSuite"
             |      test "audits", label "- audits""""
        )(WorkerResultEntry(ledger, "samples.AuditSuite.audits")) shouldBe
          Set(testIn(auditSuiteIn(ledgerSuite), "audits"), testIn(auditSuiteIn(ledgerSuite, index = 1), "audits"))
      }
      "name both if one is in the top-level suite and its name contains the nested suite's suite ID" in {
        testsNamedGiven(
          """|structure
             |  suite "LedgerSuite", class "samples.LedgerSuite"
             |    test "samples.AuditSuite.audits", label "- samples.AuditSuite.audits"
             |    suite "AuditSuite", class "samples.AuditSuite"
             |      test "audits", label "- audits""""
        )(WorkerResultEntry(ledger, "samples.AuditSuite.audits")) shouldBe
          Set(testIn(ledgerSuite, "samples.AuditSuite.audits"), testIn(auditSuiteIn(ledgerSuite), "audits"))
      }
      "name only the other if the log shows one of them running" in {
        testsNamedGiven(
          """|structure
             |  suite "LedgerSuite", class "samples.LedgerSuite"
             |    suite "AuditSuite", class "samples.AuditSuite"
             |      test "audits", label "- audits"
             |    suite "AuditSuite", class "samples.AuditSuite"
             |      test "audits", label "- audits"
             |test "audits" #1: TestStarting"""
        )(WorkerResultEntry(ledger, "samples.AuditSuite.audits")) shouldBe Set(testIn(auditSuiteIn(ledgerSuite, index = 1), "audits"))
      }
    }

    "an entry has the text of an ignored test" should {
      "name the test class, and not the test" in {
        resultGiven(ledgerSuiteWithIgnoredTest)(WorkerResultEntry(ledger, "closes")) shouldBe WorkerResultTests(Set(ledger), Set.empty)
      }
    }

    "an entry has the text of no test" should {
      "name the test class, and no test" in {
        resultGiven(ledgerSuiteNestingAuditSuite)(WorkerResultEntry(ledger, "SuiteSelector")) shouldBe WorkerResultTests(Set(ledger), Set.empty)
      }
    }
  }
}
