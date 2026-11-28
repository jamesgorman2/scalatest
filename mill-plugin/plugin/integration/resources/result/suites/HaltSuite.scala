package samples

final class HaltSuite extends StopperHoldingSuite {
  test("halts") {
    requestRunStop()
  }
}
