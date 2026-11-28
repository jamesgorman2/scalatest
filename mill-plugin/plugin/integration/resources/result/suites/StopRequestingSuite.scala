package samples

import org.scalatest.Args
import org.scalatest.Status
import org.scalatest.Stopper
import org.scalatest.funsuite.AnyFunSuite

abstract class StopRequestingSuite extends AnyFunSuite {

  @volatile private var runStopper = Option.empty[Stopper]

  // A test body cannot reach the run's stopper, so the suite holds it for the test that runs.
  override protected def runTest(testName: String, args: Args): Status = {
    runStopper = Some(args.stopper)
    super.runTest(testName, args)
  }

  protected def requestRunStop(): Unit = runStopper.foreach(_.requestStop())
}
