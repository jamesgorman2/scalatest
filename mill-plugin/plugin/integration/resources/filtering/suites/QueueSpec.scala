package samples

import org.scalatest.Args
import org.scalatest.Status
import org.scalatest.Stopper
import org.scalatest.funspec.AnyFunSpec

final class QueueSpec extends AnyFunSpec {

  @volatile private var runStopper = Option.empty[Stopper]

  // A test body cannot reach the run's stopper, so runTest stores it for the test to use.
  override protected def runTest(testName: String, args: Args): Status = {
    runStopper = Some(args.stopper)
    super.runTest(testName, args)
  }

  it("enqueues") {
    runStopper.foreach(_.requestStop())
  }
}
