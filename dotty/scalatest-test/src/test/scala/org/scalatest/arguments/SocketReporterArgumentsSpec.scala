package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class SocketReporterArgumentsSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  private final case class SocketReporter(
    flag:       String,
    argumentOf: Arguments.Parsed => Option[SocketReporterArgument],
    from:       Address => SocketReporterArgument
  )

  private val socketReporters = List(
    SocketReporter("-k", _.xmlSocketReporterArgument, XmlSocketReporterArgument.from),
    SocketReporter("-K", _.javaObjectSocketReporterArgument, JavaObjectSocketReporterArgument.from)
  )

  socketReporters.foreach { reporter =>
    val flag = reporter.flag

    s"The $flag reporter argument" when {

      "given a host and the highest port" should {
        "give the address" in {
          reporter.argumentOf(parsed(flag, "localhost", "65535")) shouldBe Some(reporter.from(Address("localhost", 65535)))
        }
      }

      "given the lowest port" should {
        "give the address" in {
          reporter.argumentOf(parsed(flag, "localhost", "10")) shouldBe Some(reporter.from(Address("localhost", 10)))
        }
      }

      "given a port above the highest" should {
        "reject it" in {
          parse(flag, "localhost", "65536") shouldBe Arguments.Invalid(flag, Seq("localhost", "65536"), "Invalid port")
        }
      }

      "given a port below the lowest" should {
        "reject it" in {
          parse(flag, "localhost", "09") shouldBe Arguments.Invalid(flag, Seq("localhost", "09"), "Invalid port")
        }
      }

      "given a port that is not an integer" should {
        "reject it" in {
          parse(flag, "localhost", "http") shouldBe Arguments.Invalid(flag, Seq("localhost", "http"), "port number must be an integer")
        }
      }

      "given a host followed by a flag" should {
        "reject it for want of a port" in {
          parse(flag, "localhost", "-Q") shouldBe
            Arguments.Invalid(flag, Seq("localhost"), s"$flag needs to be followed by a host name and port number")
        }
      }

      "given neither host nor port" should {
        "reject it" in {
          parse(flag) shouldBe Arguments.Invalid(flag, Seq.empty, s"$flag needs to be followed by a host name and port number")
        }
      }

      "given a host of one character" should {
        "reject it" in {
          parse(flag, "h", "8080") shouldBe
            Arguments.Invalid(flag, Seq("h", "8080"), s"an arg String was less than 2 in length: List($flag, h, 8080)")
        }
      }

      "repeated" should {
        "keep every address, in order" in {
          reporter.argumentOf(parsed(flag, "localhost", "8080", flag, "remote", "9090")) shouldBe Some(
            reporter.from(Address("localhost", 8080)).append(Address("remote", 9090))
          )
        }
      }

      "rendered" should {
        "parse back to the same argument" in {
          rendersArgsThatParseBack(flag, "localhost", "8080", flag, "remote", "9090")
        }
      }
    }
  }
}
