package samples

import org.scalatest.OneInstancePerTest
import org.scalatest.ParallelTestExecution
import org.scalatest.RandomTestOrder
import org.scalatest.funsuite.AnyFunSuite

final class StackSpec extends AnyFunSuite with OneInstancePerTest {

  test("pushes") {
    succeed
  }

  test("pops") {
    succeed
  }
}

final class RandomOrderStackSpec extends AnyFunSuite with RandomTestOrder {

  test("pushes") {
    succeed
  }

  test("pops") {
    succeed
  }
}

final class ParallelStackSpec extends AnyFunSuite with ParallelTestExecution {

  test("pushes") {
    succeed
  }

  test("pops") {
    succeed
  }
}
