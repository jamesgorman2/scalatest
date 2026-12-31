package fx

import org.scalatest.funsuite.AnyFunSuite

abstract class Slow extends AnyFunSuite {
  for (i <- 1 to sys.env.getOrElse("PROTO_TESTS", "12").toInt) test(s"t$i") { println(s"${getClass.getSimpleName} t$i"); Thread.sleep(500) }
}
class S1 extends Slow
class S2 extends Slow
