package samples

import org.scalatest.Args
import org.scalatest.Status
import org.scalatest.funspec.AnyFunSpec

final class OuterSpec extends AnyFunSpec {

  @volatile private var argsOfTest = Option.empty[Args]

  override protected def runTest(testName: String, args: Args): Status = {
    argsOfTest = Some(args)
    super.runTest(testName, args)
  }

  it("delegates") {
    argsOfTest.foreach(args => new InnerSuite().run(None, args))
  }
}
