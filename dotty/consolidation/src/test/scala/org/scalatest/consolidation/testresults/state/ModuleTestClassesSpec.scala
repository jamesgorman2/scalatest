package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.NotRunReason
import org.scalatest.events.{ RunOutcome, TestClassName }
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ModuleTestClassesSpec extends AnyWordSpec with should.Matchers {

  private val ledger = TestClassName("samples.LedgerSuite")
  private val invoice = TestClassName("samples.InvoiceSuite")

  private def runAssignedLedger(ending: Option[RunOutcome], workerWroteResult: Boolean = true): RunTestClasses =
    RunTestClasses(assigned = Set(ledger), ran = Set.empty, reportedAsSuites = Set.empty, notRun = Set.empty, ending, workerWroteResult)

  private val completed = runAssignedLedger(Some(RunOutcome.Completed))
  private val stopped = runAssignedLedger(Some(RunOutcome.Stopped))
  private val died = runAssignedLedger(ending = None, workerWroteResult = false)
  private val halted = stopped.copy(notRun = Set(ledger))

  private def moduleOf(runs: RunTestClasses*): ModuleTestClasses = ModuleTestClasses.none.copy(planned = Set(ledger), runs = runs.toVector)

  private def reasonsListed(module: ModuleTestClasses, halted: Boolean = false): Vector[NotRunReason] = module.decide(halted).notRun.map(_.reason)

  "A module's test classes" when {

    "a run ran or reported a planned test class" should {
      "not list a test class that a run started on, even if another worker that was assigned it died" in {
        reasonsListed(moduleOf(completed.copy(ran = Set(ledger)), died)) shouldBe empty
      }
      "not list a test class that a run started on, even if another run halted and recorded it as not run" in {
        reasonsListed(moduleOf(completed.copy(ran = Set(ledger)), halted), halted = true) shouldBe empty
      }
      "not list a test class that a run reported as a suite, even if another worker that was assigned it died" in {
        reasonsListed(moduleOf(completed.copy(reportedAsSuites = Set(ledger)), died)) shouldBe empty
      }
    }

    "a test class was not assigned to a worker" should {
      "list it as could not start if the build tool had not halted" in {
        reasonsListed(moduleOf()) shouldBe Vector(NotRunReason.CouldNotStart)
      }
      "list it as halt on failure if the build tool had halted" in {
        reasonsListed(moduleOf(), halted = true) shouldBe Vector(NotRunReason.HaltOnFailure)
      }
    }

    "a test class was assigned to one worker" should {
      for (
        (description, module) <- Vector(
          "had no run" -> moduleOf().copy(assignedWithoutRun = Set(ledger)),
          "died after its run reported that it completed" -> moduleOf(completed.copy(workerWroteResult = false)),
          "died after its run reported that it stopped" -> moduleOf(stopped.copy(workerWroteResult = false)),
          "wrote its result, but whose run did not report how it ended" -> moduleOf(completed.copy(ending = None)),
          "wrote its result, but whose run aborted" -> moduleOf(completed.copy(ending = Some(RunOutcome.Aborted)))
        )
      ) {
        s"list it as could not start if the worker $description" in {
          reasonsListed(module) shouldBe Vector(NotRunReason.CouldNotStart)
        }
      }
      "list it as could not start if the build tool had halted, but the run did not record it as not run" in {
        reasonsListed(moduleOf(died), halted = true) shouldBe Vector(NotRunReason.CouldNotStart)
      }
      "list it as could not start if the build tool had halted, but the worker had no run" in {
        reasonsListed(moduleOf().copy(assignedWithoutRun = Set(ledger)), halted = true) shouldBe Vector(NotRunReason.CouldNotStart)
      }
      "list it as halt on failure if the halted run recorded it as not run, even if the worker then died" in {
        reasonsListed(moduleOf(halted.copy(workerWroteResult = false)), halted = true) shouldBe Vector(NotRunReason.HaltOnFailure)
      }
      "list it as run stopped if the run stopped" in {
        reasonsListed(moduleOf(stopped)) shouldBe Vector(NotRunReason.RunStopped)
      }
      "not list it if the run completed" in {
        reasonsListed(moduleOf(completed)) shouldBe empty
      }
    }

    "a test class was assigned to several workers" should {
      for (
        (description, runs, isHalted, reason) <- Vector(
          ("halt on failure if every run recorded it as not run", Vector(halted, halted), true, NotRunReason.HaltOnFailure),
          ("could not start if one run recorded it as not run and another worker died", Vector(halted, died), true, NotRunReason.CouldNotStart),
          ("could not start if one worker died and another's run stopped", Vector(died, stopped), false, NotRunReason.CouldNotStart),
          ("could not start if one worker died and another's run completed", Vector(died, completed), false, NotRunReason.CouldNotStart),
          ("run stopped if one run stopped and another completed", Vector(stopped, completed), false, NotRunReason.RunStopped)
        )
      ) {
        s"list it once as $description, in either order" in {
          Vector(runs, runs.reverse).map(ordered => reasonsListed(moduleOf(ordered*), isHalted)) shouldBe Vector(Vector(reason), Vector(reason))
        }
      }
      "list it as could not start if one worker had no run and another's run completed" in {
        reasonsListed(moduleOf(completed).copy(assignedWithoutRun = Set(ledger))) shouldBe Vector(NotRunReason.CouldNotStart)
      }
      "not list it if every run completed" in {
        reasonsListed(moduleOf(completed, completed)) shouldBe empty
      }
    }

    "the test classes assigned to a worker cannot be read" should {
      val unreadable = moduleOf().copy(planned = Set(ledger, invoice), unreadableAssignments = Vector("claim.log is locked"))

      "give a failure that names each test class with no known worker, and not list it, even if the build tool had halted" in {
        unreadable.decide(halted = true) shouldBe TestClassesDecision(
          Vector.empty,
          Some("Could not find out which test classes did not run: samples.InvoiceSuite, samples.LedgerSuite\nclaim.log is locked")
        )
      }
      "give the message of each such worker in the failure" in {
        unreadable.copy(unreadableAssignments = Vector("claim.log is locked", "claim.log is missing")).decide(halted = false).failure.map(_.linesIterator.drop(1).toVector) shouldBe
          Some(Vector("claim.log is locked", "claim.log is missing"))
      }
      "still list a test class that is assigned to another worker, and not name it in the failure" in {
        unreadable.copy(runs = Vector(stopped)).decide(halted = false) shouldBe TestClassesDecision(
          Vector(TestClassNotRun(ledger, NotRunReason.RunStopped)),
          Some("Could not find out which test classes did not run: samples.InvoiceSuite\nclaim.log is locked")
        )
      }
      "not list a test class that a run ran, or name it in the failure, even if it has no known worker" in {
        val ranLedger = completed.copy(assigned = Set.empty, ran = Set(ledger))
        unreadable.copy(runs = Vector(ranLedger)).decide(halted = false) shouldBe TestClassesDecision(
          Vector.empty,
          Some("Could not find out which test classes did not run: samples.InvoiceSuite\nclaim.log is locked")
        )
      }
      "give no failure if every planned test class has a known worker" in {
        unreadable.copy(assignedWithoutRun = Set(ledger, invoice)).decide(halted = false).failure shouldBe None
      }
    }
  }
}
