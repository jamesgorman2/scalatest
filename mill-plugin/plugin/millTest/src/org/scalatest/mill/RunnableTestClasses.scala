package org.scalatest.mill

import org.scalatest.Args
import org.scalatest.BeforeAndAfterEach
import org.scalatest.DoNotDiscover
import org.scalatest.Status
import org.scalatest.SucceededStatus
import org.scalatest.Suite
import org.scalatest.TestsBeforeNestedSuites
import org.scalatest.WrapWith
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName
import org.scalatest.funspec.AnyFunSpec

/** Test classes that both ScalaTest's `Framework` and an in-memory test worker can run. */
private[mill] object RunnableTestClasses {

  val opens: TestName = TestName("opens the ledger")

  val ledger: InMemoryTestClass =
    InMemoryTestClass(
      nameOf[LedgerSuite],
      tests = Seq(opens, TestName("closes the ledger")),
      scopes = Seq(TestScope("at the end of the year", Seq("archives the ledger"))),
      nestedSuites = Seq(NestedSuite(nameOf[LedgerAuditSuite].value, Seq("audits the ledger")))
    )

  val lockedLedger: InMemoryTestClass = InMemoryTestClass(nameOf[LockedLedgerSuite], Seq(opens, TestName("closes the ledger")))

  val statement: InMemoryTestClass = InMemoryTestClass(nameOf[StatementSuite], Seq(TestName("prints a statement")))

  val canceledAndIgnoredLedger: InMemoryTestClass = {
    val closes = TestName("closes the ledger")
    InMemoryTestClass(nameOf[CanceledAndIgnoredLedgerSuite], Seq(opens, closes), ignoredTests = Set(closes))
  }

  val stopping: InMemoryTestClass =
    InMemoryTestClass(nameOf[StoppingSuite], Seq(TestName("stops the run"), TestName("closes the ledger")))

  val stoppingInNestedSuite: InMemoryTestClass =
    InMemoryTestClass(
      nameOf[StoppingInNestedSuite],
      tests = Nil,
      nestedSuites = Seq(NestedSuite(nameOf[StoppingBeforeTestsSuite].value, Seq("closes the ledger")))
    )

  val unreadable: InMemoryTestClass = InMemoryTestClass(nameOf[UnreadableSuite], tests = Nil)

  val wrappedLedger: InMemoryTestClass =
    InMemoryTestClass(nameOf[WrappedLedger], Seq(TestName("opens WrappedLedger")), wrapper = Some(nameOf[LedgerWrapper]))

  private def nameOf[C](using testClass: reflect.ClassTag[C]): TestClassName = TestClassName(testClass.runtimeClass.getName)
}

@DoNotDiscover
private final class LedgerSuite extends AnyFunSpec with TestsBeforeNestedSuites {

  override def nestedSuites: IndexedSeq[Suite] = Vector(new LedgerAuditSuite)

  it("opens the ledger") { fail("opens the ledger failed") }

  it("closes the ledger") {}

  describe("at the end of the year") {
    it("archives the ledger") {}
  }
}

@DoNotDiscover
private final class LedgerAuditSuite extends AnyFunSpec {

  it("audits the ledger") {}
}

@DoNotDiscover
private final class LockedLedgerSuite extends AnyFunSpec with BeforeAndAfterEach {

  private var isOpen: Boolean = false

  override def beforeEach(): Unit = {
    if (isOpen) throw new IllegalStateException(s"${ getClass.getName } aborted")
    isOpen = true
  }

  it("opens the ledger") {}

  it("closes the ledger") {}
}

@DoNotDiscover
private final class CanceledAndIgnoredLedgerSuite extends AnyFunSpec {

  it("opens the ledger") { cancel("opens the ledger canceled") }

  ignore("closes the ledger") {}
}

@DoNotDiscover
private final class StatementSuite extends AnyFunSpec {

  override protected def runTests(testName: Option[String], args: Args): Status = SucceededStatus

  it("prints a statement") {}
}

@DoNotDiscover
private final class StoppingSuite extends AnyFunSpec {

  override protected def runTest(testName: String, args: Args): Status = {
    args.stopper.requestStop()
    super.runTest(testName, args)
  }

  it("stops the run") {}

  it("closes the ledger") {}
}

@DoNotDiscover
private final class StoppingInNestedSuite extends AnyFunSpec {

  override def nestedSuites: IndexedSeq[Suite] = Vector(new StoppingBeforeTestsSuite)
}

@DoNotDiscover
private final class StoppingBeforeTestsSuite extends AnyFunSpec {

  override protected def runTests(testName: Option[String], args: Args): Status = {
    args.stopper.requestStop()
    super.runTests(testName, args)
  }

  it("closes the ledger") {}
}

@DoNotDiscover
private final class UnreadableSuite extends AnyFunSpec {

  override def tags: Map[String, Set[String]] = throw new IllegalStateException("the tags cannot be read")
}

@DoNotDiscover
@WrapWith(classOf[LedgerWrapper])
private final class WrappedLedger

@DoNotDiscover
private final class LedgerWrapper(wrapped: Class[?]) extends AnyFunSpec {

  it(s"opens ${ wrapped.getSimpleName }") {}
}
