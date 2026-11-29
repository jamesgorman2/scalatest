package samples

import org.scalatest.Args
import org.scalatest.Status
import org.scalatest.Stopper
import org.scalatest.funsuite.AnyFunSuite

final class HaltSuite extends AnyFunSuite {

  @volatile private var runStopper = Option.empty[Stopper]

  // A test body cannot reach the run's stopper, so runTest keeps it for the test.
  override protected def runTest(testName: String, args: Args): Status = {
    runStopper = Some(args.stopper)
    super.runTest(testName, args)
  }

  test("halts") {
    runStopper.foreach(_.requestStop())
  }
}
