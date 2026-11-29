package samples

import java.util.concurrent.atomic.AtomicInteger
import org.scalatest.Args
import org.scalatest.Status
import org.scalatest.funspec.AnyFunSpec

final class RetrySpec extends AnyFunSpec {

  private val executions = new AtomicInteger

  override protected def runTest(testName: String, args: Args): Status = {
    val first = super.runTest(testName, args)
    if (first.succeeds()) first else super.runTest(testName, args)
  }

  it("retries") {
    assert(executions.incrementAndGet() > 1)
  }
}
