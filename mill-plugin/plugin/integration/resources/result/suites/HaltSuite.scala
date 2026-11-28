package samples

final class HaltSuite extends StopRequestingSuite {
  test("halts") {
    requestRunStop()
  }
}
