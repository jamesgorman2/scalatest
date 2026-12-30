package samples

import org.scalatest.Suite
import org.scalatest.WrapWith
import org.scalatest.funsuite.AnyFunSuite
import scala.annotation.unused

final class RetryingSuite(@unused wrapped: Class[? <: Suite]) extends Suite

@WrapWith(classOf[RetryingSuite])
final class LedgerSuite extends AnyFunSuite
