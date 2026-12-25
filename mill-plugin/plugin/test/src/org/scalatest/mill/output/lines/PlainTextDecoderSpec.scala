package org.scalatest.mill.output.lines

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class PlainTextDecoderSpec extends AnyWordSpec with should.Matchers {

  private def decoded(text: String, charset: Charset = StandardCharsets.UTF_8): String = new PlainTextDecoder(charset).decode(text.getBytes(charset))

  "A plain text decoder" when {
    "given a charset other than UTF-8" should {
      "decode the line with it" in {
        decoded("naïve € line\n", Charset.forName("windows-1252")) shouldBe "naïve € line\n"
      }
    }

    "given malformed bytes" should {
      "decode them to the replacement character" in {
        new PlainTextDecoder(StandardCharsets.UTF_8).decode(Array[Byte]('a', 0xff.toByte, 'b', '\n')) shouldBe "a\ufffdb\n"
      }
    }

    "given a line holding a lone carriage return" should {
      "keep it in the line" in {
        decoded("50%\r100%\n") shouldBe "50%\r100%\n"
      }
    }

    "given a line holding escape sequences other than colour" should {
      "remove a control sequence" in {
        decoded("\u001b[2K\u001b[1Gcompiling\n") shouldBe "compiling\n"
      }
      "remove a hyperlink and keep its text" in {
        decoded("see \u001b]8;;https://example.com\u0007the docs\u001b]8;;\u001b\\\n") shouldBe "see the docs\n"
      }
      "remove a two-character escape" in {
        decoded("\u001b7saved\u001bM\n") shouldBe "saved\n"
      }
      "remove a character set selection" in {
        decoded("\u001b(Bplain\n") shouldBe "plain\n"
      }
    }
  }
}
